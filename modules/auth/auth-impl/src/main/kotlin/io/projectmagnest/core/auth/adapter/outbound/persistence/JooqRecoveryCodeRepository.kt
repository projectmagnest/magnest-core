package io.projectmagnest.core.auth.adapter.outbound.persistence

import io.projectmagnest.core.auth.adapter.outbound.persistence.jooq.tables.references.RECOVERY_CODE
import io.projectmagnest.core.auth.application.port.RecoveryCodeRepository
import io.projectmagnest.core.auth.domain.TokenHash
import org.jooq.DSLContext
import org.springframework.stereotype.Repository
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID

@Repository
class JooqRecoveryCodeRepository(
    private val dsl: DSLContext,
    private val newId: () -> UUID = UUID::randomUUID,
) : RecoveryCodeRepository {
    override fun replaceAll(
        userId: UUID,
        hashes: List<TokenHash>,
    ) {
        deleteAll(userId)
        hashes.forEach { hash ->
            dsl
                .insertInto(RECOVERY_CODE)
                .set(RECOVERY_CODE.ID, newId())
                .set(RECOVERY_CODE.USER_ID, userId)
                .set(RECOVERY_CODE.CODE_HASH, hash.bytes)
                .execute()
        }
    }

    override fun countUnused(userId: UUID): Int =
        dsl.fetchCount(RECOVERY_CODE, RECOVERY_CODE.USER_ID.eq(userId).and(RECOVERY_CODE.USED_AT.isNull))

    /** One conditional update, so two requests with the same code cannot both use it. */
    override fun use(
        userId: UUID,
        hash: TokenHash,
        at: Instant,
    ): Boolean =
        dsl
            .update(RECOVERY_CODE)
            .set(RECOVERY_CODE.USED_AT, at.atOffset(ZoneOffset.UTC))
            .where(RECOVERY_CODE.USER_ID.eq(userId))
            .and(RECOVERY_CODE.CODE_HASH.eq(hash.bytes))
            .and(RECOVERY_CODE.USED_AT.isNull)
            .execute() == 1

    override fun deleteAll(userId: UUID) {
        dsl.deleteFrom(RECOVERY_CODE).where(RECOVERY_CODE.USER_ID.eq(userId)).execute()
    }
}
