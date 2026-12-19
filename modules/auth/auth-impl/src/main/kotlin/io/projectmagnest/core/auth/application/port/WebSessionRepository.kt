package io.projectmagnest.core.auth.application.port

import io.projectmagnest.core.auth.domain.TokenHash
import io.projectmagnest.core.auth.domain.WebSession
import java.time.Instant
import java.util.UUID

/** Stores browser sessions. */
interface WebSessionRepository {
    fun insert(session: WebSession)

    fun findByTokenHash(hash: TokenHash): WebSession?

    fun recordUse(
        id: UUID,
        at: Instant,
    )

    fun delete(id: UUID)
}
