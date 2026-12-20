package io.projectmagnest.core.auth.adapter.outbound.persistence

import io.projectmagnest.core.auth.adapter.outbound.persistence.jooq.tables.records.PendingSignInRecord
import io.projectmagnest.core.auth.adapter.outbound.persistence.jooq.tables.references.PENDING_SIGN_IN
import io.projectmagnest.core.auth.application.port.PendingSignInRepository
import io.projectmagnest.core.auth.domain.PendingSignIn
import io.projectmagnest.core.auth.domain.TokenHash
import org.jooq.DSLContext
import org.springframework.stereotype.Repository
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID

@Repository
class JooqPendingSignInRepository(
    private val dsl: DSLContext,
) : PendingSignInRepository {
    override fun insert(pending: PendingSignIn) {
        dsl
            .insertInto(PENDING_SIGN_IN)
            .set(PENDING_SIGN_IN.ID, pending.id)
            .set(PENDING_SIGN_IN.USER_ID, pending.userId)
            .set(PENDING_SIGN_IN.TOKEN_HASH, pending.tokenHash.bytes)
            .set(PENDING_SIGN_IN.CREATED_AT, pending.createdAt.atOffset(ZoneOffset.UTC))
            .set(PENDING_SIGN_IN.EXPIRES_AT, pending.expiresAt.atOffset(ZoneOffset.UTC))
            .execute()
    }

    override fun findByTokenHash(hash: TokenHash): PendingSignIn? =
        dsl
            .selectFrom(PENDING_SIGN_IN)
            .where(PENDING_SIGN_IN.TOKEN_HASH.eq(hash.bytes))
            .fetchOne()
            ?.toDomain()

    override fun delete(id: UUID) {
        dsl.deleteFrom(PENDING_SIGN_IN).where(PENDING_SIGN_IN.ID.eq(id)).execute()
    }

    override fun deleteByUser(userId: UUID) {
        dsl.deleteFrom(PENDING_SIGN_IN).where(PENDING_SIGN_IN.USER_ID.eq(userId)).execute()
    }

    override fun deleteExpiredSince(before: Instant): Int =
        dsl.deleteFrom(PENDING_SIGN_IN).where(PENDING_SIGN_IN.EXPIRES_AT.lt(before.atOffset(ZoneOffset.UTC))).execute()

    private fun PendingSignInRecord.toDomain() =
        PendingSignIn(id, userId, TokenHash(tokenHash), createdAt.toInstant(), expiresAt.toInstant())
}
