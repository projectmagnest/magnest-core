package io.projectmagnest.core.auth.domain

import java.time.Duration
import java.time.Instant
import java.util.UUID

/**
 * The step between a right password and the second factor code (CORE-AUTH-5): the browser holds a token for it in a
 * short-lived cookie. It is not a session; nothing else works with it.
 */
data class PendingSignIn(
    val id: UUID,
    val userId: UUID,
    val tokenHash: TokenHash,
    val createdAt: Instant,
    val expiresAt: Instant,
) {
    fun isExpired(now: Instant): Boolean = !now.isBefore(expiresAt)

    companion object {
        val LIFETIME: Duration = Duration.ofMinutes(5)
    }
}
