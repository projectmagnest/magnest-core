package io.projectmagnest.core.auth.domain

import java.time.Duration
import java.time.Instant
import java.util.UUID

/** One signed-in browser (CORE-AUTH-3). */
data class WebSession(
    val id: UUID,
    /** Id of the user in the users context. */
    val userId: UUID,
    val tokenHash: TokenHash,
    val browser: String?,
    val createdAt: Instant,
    val lastUsedAt: Instant,
) {
    /** A browser stays signed in until Magnest has not been used in it for 30 days. */
    fun isExpired(now: Instant): Boolean = !now.isBefore(lastUsedAt.plus(IDLE_TIMEOUT))

    /** Use is recorded at most once a minute, so that every request does not write to the database. */
    fun shouldRecordUse(now: Instant): Boolean = !now.isBefore(lastUsedAt.plus(RECORD_USE_INTERVAL))

    companion object {
        val IDLE_TIMEOUT: Duration = Duration.ofDays(30)
        val RECORD_USE_INTERVAL: Duration = Duration.ofMinutes(1)
        const val MAX_BROWSER_LENGTH = 200

        fun browserOf(userAgent: String?): String? = userAgent?.trim()?.take(MAX_BROWSER_LENGTH)?.ifEmpty { null }
    }
}
