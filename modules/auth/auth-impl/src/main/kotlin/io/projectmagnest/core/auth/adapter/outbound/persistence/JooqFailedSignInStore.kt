package io.projectmagnest.core.auth.adapter.outbound.persistence

import io.projectmagnest.core.auth.adapter.outbound.persistence.jooq.tables.references.FAILED_SIGN_IN
import io.projectmagnest.core.auth.application.port.FailedSignInStore
import io.projectmagnest.core.auth.domain.LoginKey
import io.projectmagnest.core.common.throttle.FailedAttempts
import org.jooq.DSLContext
import org.springframework.stereotype.Repository
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import java.time.Instant
import java.time.ZoneOffset

@Repository
class JooqFailedSignInStore(
    private val dsl: DSLContext,
) : FailedSignInStore {
    /**
     * One statement that creates the row if needed and locks it: `INSERT … ON CONFLICT DO UPDATE` always returns the
     * row and holds its lock until the transaction ends. Even the first attempts of parallel requests wait for each
     * other, and a row that another request just deleted (after a right password) is simply created again.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    override fun lock(
        key: LoginKey,
        address: String,
        now: Instant,
    ): FailedAttempts {
        val record =
            dsl
                .insertInto(FAILED_SIGN_IN)
                .set(FAILED_SIGN_IN.LOGIN_KEY, key.value)
                .set(FAILED_SIGN_IN.ADDRESS, address)
                .set(FAILED_SIGN_IN.FAILED_COUNT, 0)
                .set(FAILED_SIGN_IN.LAST_FAILED_AT, now.atOffset(ZoneOffset.UTC))
                .onConflict(FAILED_SIGN_IN.LOGIN_KEY, FAILED_SIGN_IN.ADDRESS)
                .doUpdate()
                .set(FAILED_SIGN_IN.LOGIN_KEY, key.value)
                .returning(FAILED_SIGN_IN.FAILED_COUNT, FAILED_SIGN_IN.BLOCKED_UNTIL)
                .fetchSingle()
        return FailedAttempts(record.failedCount ?: 0, record.blockedUntil?.toInstant())
    }

    override fun save(
        key: LoginKey,
        address: String,
        attempts: FailedAttempts,
        now: Instant,
    ) {
        dsl
            .update(FAILED_SIGN_IN)
            .set(FAILED_SIGN_IN.FAILED_COUNT, attempts.count)
            .set(FAILED_SIGN_IN.LAST_FAILED_AT, now.atOffset(ZoneOffset.UTC))
            .set(FAILED_SIGN_IN.BLOCKED_UNTIL, attempts.blockedUntil?.atOffset(ZoneOffset.UTC))
            .where(FAILED_SIGN_IN.LOGIN_KEY.eq(key.value))
            .and(FAILED_SIGN_IN.ADDRESS.eq(address))
            .execute()
    }

    override fun clearAll(key: LoginKey) {
        dsl.deleteFrom(FAILED_SIGN_IN).where(FAILED_SIGN_IN.LOGIN_KEY.eq(key.value)).execute()
    }

    override fun clear(
        key: LoginKey,
        address: String,
    ) {
        dsl
            .deleteFrom(FAILED_SIGN_IN)
            .where(FAILED_SIGN_IN.LOGIN_KEY.eq(key.value))
            .and(FAILED_SIGN_IN.ADDRESS.eq(address))
            .execute()
    }

    override fun deleteIdleSince(before: Instant): Int =
        dsl
            .deleteFrom(FAILED_SIGN_IN)
            .where(FAILED_SIGN_IN.LAST_FAILED_AT.lt(before.atOffset(ZoneOffset.UTC)))
            .execute()
}
