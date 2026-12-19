package io.projectmagnest.core.setup.domain

import java.time.Duration
import java.time.Instant

/**
 * Wrong setup codes from one network address (CORE-START-4). After [FREE_ATTEMPTS] wrong codes in a row, each
 * further attempt has to wait: 30 seconds, then twice as long each time, up to 15 minutes. Counted per address, so a
 * stranger cannot block the owner; kept in memory, because a restart creates a new code anyway.
 */
data class FailedAttempts(
    val count: Int,
    val blockedUntil: Instant?,
) {
    /** How long the next attempt has to wait, or `null` if it may try now. */
    fun waitLeft(now: Instant): Duration? = blockedUntil?.takeIf { now.isBefore(it) }?.let { Duration.between(now, it) }

    fun afterFailure(now: Instant): FailedAttempts {
        val failures = count + 1
        if (failures < FREE_ATTEMPTS) return FailedAttempts(failures, null)
        val doublings = (failures - FREE_ATTEMPTS).coerceAtMost(MAX_DOUBLINGS)
        val wait = FIRST_WAIT.multipliedBy(1L shl doublings).coerceAtMost(MAX_WAIT)
        return FailedAttempts(failures, now.plus(wait))
    }

    companion object {
        const val FREE_ATTEMPTS = 5
        val FIRST_WAIT: Duration = Duration.ofSeconds(30)
        val MAX_WAIT: Duration = Duration.ofMinutes(15)
        private const val MAX_DOUBLINGS = 10
        val NONE = FailedAttempts(0, null)

        private fun Duration.coerceAtMost(max: Duration): Duration = if (this > max) max else this
    }
}
