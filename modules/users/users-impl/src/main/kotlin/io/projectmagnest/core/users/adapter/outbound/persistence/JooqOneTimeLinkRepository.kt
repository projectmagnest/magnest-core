package io.projectmagnest.core.users.adapter.outbound.persistence

import io.projectmagnest.core.users.adapter.outbound.persistence.jooq.tables.references.ONE_TIME_LINK
import io.projectmagnest.core.users.api.UserId
import io.projectmagnest.core.users.application.port.OneTimeLinkRepository
import io.projectmagnest.core.users.domain.OneTimeLink
import org.jooq.Condition
import org.jooq.DSLContext
import org.springframework.stereotype.Repository
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneOffset

@Repository
class JooqOneTimeLinkRepository(
    private val dsl: DSLContext,
) : OneTimeLinkRepository {
    override fun insert(link: OneTimeLink) {
        dsl
            .insertInto(ONE_TIME_LINK)
            .set(ONE_TIME_LINK.ID, link.id)
            .set(ONE_TIME_LINK.KIND, RESET)
            .set(ONE_TIME_LINK.TOKEN_HASH, link.tokenHash)
            .set(ONE_TIME_LINK.TOKEN_START, link.tokenStart)
            .set(ONE_TIME_LINK.USER_ID, link.userId.value)
            .set(ONE_TIME_LINK.CREATED_BY, link.createdBy?.value)
            .set(ONE_TIME_LINK.CREATED_AT, link.createdAt.utc())
            .set(ONE_TIME_LINK.EXPIRES_AT, link.expiresAt.utc())
            .execute()
    }

    override fun cancelOpenResetLinks(
        userId: UserId,
        now: Instant,
    ) {
        dsl
            .update(ONE_TIME_LINK)
            .set(ONE_TIME_LINK.CANCELLED_AT, now.utc())
            .where(ONE_TIME_LINK.USER_ID.eq(userId.value))
            .and(openReset(now))
            .execute()
    }

    override fun findOpenResetLinkUser(
        tokenHash: ByteArray,
        now: Instant,
    ): UserId? =
        dsl
            .select(ONE_TIME_LINK.USER_ID)
            .from(ONE_TIME_LINK)
            .where(ONE_TIME_LINK.TOKEN_HASH.eq(tokenHash))
            .and(openReset(now))
            .fetchOne(ONE_TIME_LINK.USER_ID)
            ?.let(::UserId)

    override fun useResetLink(
        tokenHash: ByteArray,
        now: Instant,
    ): UserId? =
        dsl
            .update(ONE_TIME_LINK)
            .set(ONE_TIME_LINK.USED_AT, now.utc())
            .where(ONE_TIME_LINK.TOKEN_HASH.eq(tokenHash))
            .and(openReset(now))
            .returning(ONE_TIME_LINK.USER_ID)
            .fetchOne(ONE_TIME_LINK.USER_ID)
            ?.let(::UserId)

    override fun deleteExpiredBefore(before: Instant): Int =
        dsl.deleteFrom(ONE_TIME_LINK).where(ONE_TIME_LINK.EXPIRES_AT.lt(before.utc())).execute()

    private fun openReset(now: Instant): Condition =
        ONE_TIME_LINK.KIND
            .eq(RESET)
            .and(ONE_TIME_LINK.USED_AT.isNull)
            .and(ONE_TIME_LINK.CANCELLED_AT.isNull)
            .and(ONE_TIME_LINK.EXPIRES_AT.gt(now.utc()))

    private fun Instant.utc(): OffsetDateTime = atOffset(ZoneOffset.UTC)

    private companion object {
        const val RESET = "reset"
    }
}
