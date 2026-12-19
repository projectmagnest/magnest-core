package io.projectmagnest.core.auth.adapter.outbound.persistence

import io.projectmagnest.core.auth.adapter.outbound.persistence.jooq.tables.records.WebSessionRecord
import io.projectmagnest.core.auth.adapter.outbound.persistence.jooq.tables.references.WEB_SESSION
import io.projectmagnest.core.auth.application.port.WebSessionRepository
import io.projectmagnest.core.auth.domain.TokenHash
import io.projectmagnest.core.auth.domain.WebSession
import org.jooq.DSLContext
import org.springframework.stereotype.Repository
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID

@Repository
class JooqWebSessionRepository(
    private val dsl: DSLContext,
) : WebSessionRepository {
    override fun insert(session: WebSession) {
        dsl
            .insertInto(WEB_SESSION)
            .set(WEB_SESSION.ID, session.id)
            .set(WEB_SESSION.USER_ID, session.userId)
            .set(WEB_SESSION.TOKEN_HASH, session.tokenHash.bytes)
            .set(WEB_SESSION.BROWSER, session.browser)
            .set(WEB_SESSION.CREATED_AT, session.createdAt.atOffset(ZoneOffset.UTC))
            .set(WEB_SESSION.LAST_USED_AT, session.lastUsedAt.atOffset(ZoneOffset.UTC))
            .execute()
    }

    override fun findByTokenHash(hash: TokenHash): WebSession? =
        dsl
            .selectFrom(WEB_SESSION)
            .where(WEB_SESSION.TOKEN_HASH.eq(hash.bytes))
            .fetchOne()
            ?.toDomain()

    override fun recordUse(
        id: UUID,
        at: Instant,
    ) {
        dsl
            .update(WEB_SESSION)
            .set(WEB_SESSION.LAST_USED_AT, at.atOffset(ZoneOffset.UTC))
            .where(WEB_SESSION.ID.eq(id))
            .execute()
    }

    override fun delete(id: UUID) {
        dsl.deleteFrom(WEB_SESSION).where(WEB_SESSION.ID.eq(id)).execute()
    }

    private fun WebSessionRecord.toDomain() =
        WebSession(
            id = id,
            userId = userId,
            tokenHash = TokenHash(tokenHash),
            browser = browser,
            createdAt = createdAt.toInstant(),
            lastUsedAt = lastUsedAt.toInstant(),
        )
}
