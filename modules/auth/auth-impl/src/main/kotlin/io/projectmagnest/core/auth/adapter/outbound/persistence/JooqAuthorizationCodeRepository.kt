package io.projectmagnest.core.auth.adapter.outbound.persistence

import io.projectmagnest.core.auth.adapter.outbound.persistence.jooq.tables.records.AuthorizationCodeRecord
import io.projectmagnest.core.auth.adapter.outbound.persistence.jooq.tables.references.AUTHORIZATION_CODE
import io.projectmagnest.core.auth.application.port.AuthorizationCodeRepository
import io.projectmagnest.core.auth.domain.AppClient
import io.projectmagnest.core.auth.domain.AuthorizationCode
import io.projectmagnest.core.auth.domain.Scopes
import io.projectmagnest.core.auth.domain.TokenHash
import org.jooq.DSLContext
import org.springframework.stereotype.Repository
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID

@Repository
class JooqAuthorizationCodeRepository(
    private val dsl: DSLContext,
) : AuthorizationCodeRepository {
    override fun insert(code: AuthorizationCode) {
        dsl
            .insertInto(AUTHORIZATION_CODE)
            .set(AUTHORIZATION_CODE.CODE_HASH, code.codeHash.bytes)
            .set(AUTHORIZATION_CODE.USER_ID, code.userId)
            .set(AUTHORIZATION_CODE.CLIENT_ID, code.client.id)
            .set(AUTHORIZATION_CODE.PLATFORM, code.platform)
            .set(AUTHORIZATION_CODE.REDIRECT_URI, code.redirectUri)
            .set(AUTHORIZATION_CODE.CODE_CHALLENGE, code.codeChallenge)
            .set(AUTHORIZATION_CODE.SCOPES, Scopes.format(code.scopes))
            .set(AUTHORIZATION_CODE.EXPIRES_AT, code.expiresAt.atOffset(ZoneOffset.UTC))
            .execute()
    }

    @Transactional(propagation = Propagation.MANDATORY)
    override fun lock(hash: TokenHash): AuthorizationCode? =
        dsl
            .selectFrom(AUTHORIZATION_CODE)
            .where(AUTHORIZATION_CODE.CODE_HASH.eq(hash.bytes))
            .forUpdate()
            .fetchOne()
            ?.toDomain()

    override fun markUsed(
        hash: TokenHash,
        at: Instant,
        accessTokenId: UUID,
    ) {
        dsl
            .update(AUTHORIZATION_CODE)
            .set(AUTHORIZATION_CODE.USED_AT, at.atOffset(ZoneOffset.UTC))
            .set(AUTHORIZATION_CODE.ACCESS_TOKEN_ID, accessTokenId)
            .where(AUTHORIZATION_CODE.CODE_HASH.eq(hash.bytes))
            .execute()
    }

    override fun deleteExpiredSince(before: Instant): Int =
        dsl
            .deleteFrom(AUTHORIZATION_CODE)
            .where(AUTHORIZATION_CODE.EXPIRES_AT.lt(before.atOffset(ZoneOffset.UTC)))
            .execute()

    override fun deleteByUser(userId: UUID) {
        dsl.deleteFrom(AUTHORIZATION_CODE).where(AUTHORIZATION_CODE.USER_ID.eq(userId)).execute()
    }

    private fun AuthorizationCodeRecord.toDomain(): AuthorizationCode? =
        AppClient.byId(clientId)?.let { client ->
            AuthorizationCode(
                codeHash = TokenHash(codeHash),
                userId = userId,
                client = client,
                platform = platform,
                redirectUri = redirectUri,
                codeChallenge = codeChallenge,
                scopes = Scopes.parse(scopes),
                expiresAt = expiresAt.toInstant(),
                usedAt = usedAt?.toInstant(),
                accessTokenId = accessTokenId,
            )
        }
}
