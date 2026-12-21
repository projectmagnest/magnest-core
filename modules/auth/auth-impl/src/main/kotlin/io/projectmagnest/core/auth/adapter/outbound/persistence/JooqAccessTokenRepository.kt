package io.projectmagnest.core.auth.adapter.outbound.persistence

import io.projectmagnest.core.auth.adapter.outbound.persistence.jooq.tables.records.AccessTokenRecord
import io.projectmagnest.core.auth.adapter.outbound.persistence.jooq.tables.references.ACCESS_TOKEN
import io.projectmagnest.core.auth.application.port.AccessTokenRepository
import io.projectmagnest.core.auth.domain.AccessToken
import io.projectmagnest.core.auth.domain.AppClient
import io.projectmagnest.core.auth.domain.Scopes
import io.projectmagnest.core.auth.domain.TokenHash
import org.jooq.DSLContext
import org.springframework.stereotype.Repository
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID

@Repository
class JooqAccessTokenRepository(
    private val dsl: DSLContext,
) : AccessTokenRepository {
    override fun insert(token: AccessToken) {
        dsl
            .insertInto(ACCESS_TOKEN)
            .set(ACCESS_TOKEN.ID, token.id)
            .set(ACCESS_TOKEN.USER_ID, token.userId)
            .set(ACCESS_TOKEN.CLIENT_ID, token.client.id)
            .set(ACCESS_TOKEN.PLATFORM, token.platform)
            .set(ACCESS_TOKEN.SCOPES, Scopes.format(token.scopes))
            .set(ACCESS_TOKEN.TOKEN_HASH, token.tokenHash.bytes)
            .set(ACCESS_TOKEN.CREATED_AT, token.createdAt.atOffset(ZoneOffset.UTC))
            .set(ACCESS_TOKEN.LAST_USED_AT, token.lastUsedAt.atOffset(ZoneOffset.UTC))
            .execute()
    }

    override fun findByTokenHash(hash: TokenHash): AccessToken? =
        dsl
            .selectFrom(ACCESS_TOKEN)
            .where(ACCESS_TOKEN.TOKEN_HASH.eq(hash.bytes))
            .fetchOne()
            ?.toDomain()

    override fun recordUse(
        id: UUID,
        at: Instant,
    ) {
        dsl
            .update(ACCESS_TOKEN)
            .set(ACCESS_TOKEN.LAST_USED_AT, at.atOffset(ZoneOffset.UTC))
            .where(ACCESS_TOKEN.ID.eq(id))
            .execute()
    }

    override fun delete(id: UUID): Boolean = dsl.deleteFrom(ACCESS_TOKEN).where(ACCESS_TOKEN.ID.eq(id)).execute() == 1

    override fun findByUser(userId: UUID): List<AccessToken> =
        dsl
            .selectFrom(ACCESS_TOKEN)
            .where(ACCESS_TOKEN.USER_ID.eq(userId))
            .orderBy(ACCESS_TOKEN.LAST_USED_AT.desc())
            .fetch()
            .mapNotNull { it.toDomain() }

    override fun deleteByUserExcept(
        userId: UUID,
        keep: UUID?,
    ): Int {
        val condition = ACCESS_TOKEN.USER_ID.eq(userId)
        return dsl
            .deleteFrom(ACCESS_TOKEN)
            .where(if (keep == null) condition else condition.and(ACCESS_TOKEN.ID.ne(keep)))
            .execute()
    }

    override fun deleteOfUser(
        id: UUID,
        userId: UUID,
    ): Boolean =
        dsl
            .deleteFrom(ACCESS_TOKEN)
            .where(ACCESS_TOKEN.ID.eq(id))
            .and(ACCESS_TOKEN.USER_ID.eq(userId))
            .execute() == 1

    override fun deleteUnusedSince(before: Instant): Int =
        dsl.deleteFrom(ACCESS_TOKEN).where(ACCESS_TOKEN.LAST_USED_AT.lt(before.atOffset(ZoneOffset.UTC))).execute()

    override fun deleteAll(): Int = dsl.deleteFrom(ACCESS_TOKEN).execute()

    /** A token of a client this server no longer knows does not work; it is left out. */
    private fun AccessTokenRecord.toDomain(): AccessToken? =
        AppClient.byId(clientId)?.let { client ->
            AccessToken(
                id = id,
                userId = userId,
                client = client,
                platform = platform,
                scopes = Scopes.parse(scopes),
                tokenHash = TokenHash(tokenHash),
                createdAt = createdAt.toInstant(),
                lastUsedAt = lastUsedAt.toInstant(),
            )
        }
}
