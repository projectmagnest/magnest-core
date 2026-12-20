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

    /** All sessions of a user, most recently used first. */
    fun findByUser(userId: UUID): List<WebSession>

    /** Deletes every session of [userId] except [keep] (if given). Returns how many. */
    fun deleteByUserExcept(
        userId: UUID,
        keep: UUID?,
    ): Int

    /** Deletes the session [id] if it belongs to [userId]. Returns whether it did. */
    fun deleteOfUser(
        id: UUID,
        userId: UUID,
    ): Boolean

    /** Deletes sessions last used before [before]. Returns how many. */
    fun deleteUnusedSince(before: Instant): Int
}
