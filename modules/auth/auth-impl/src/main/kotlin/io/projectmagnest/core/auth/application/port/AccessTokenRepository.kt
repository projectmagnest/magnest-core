package io.projectmagnest.core.auth.application.port

import io.projectmagnest.core.auth.domain.AccessToken
import io.projectmagnest.core.auth.domain.TokenHash
import java.time.Instant
import java.util.UUID

/** Stores the access tokens of apps and extensions (CORE-AUTH-7). Revoking one deletes it. */
interface AccessTokenRepository {
    fun insert(token: AccessToken)

    fun findByTokenHash(hash: TokenHash): AccessToken?

    fun recordUse(
        id: UUID,
        at: Instant,
    )

    fun delete(id: UUID): Boolean

    /** All tokens of a user, most recently used first. */
    fun findByUser(userId: UUID): List<AccessToken>

    /** Deletes every token of [userId] except [keep] (if given). Returns how many. */
    fun deleteByUserExcept(
        userId: UUID,
        keep: UUID?,
    ): Int

    /** Deletes the token [id] if it belongs to [userId]. Returns whether it did. */
    fun deleteOfUser(
        id: UUID,
        userId: UUID,
    ): Boolean

    /** Deletes tokens last used before [before]. Returns how many. */
    fun deleteUnusedSince(before: Instant): Int

    /** Deletes the tokens of every user. Returns how many. */
    fun deleteAll(): Int
}
