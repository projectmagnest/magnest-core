package io.projectmagnest.core.common.throttle

import java.time.Duration
import java.time.Instant

/**
 * Wrong attempts in a row from one place: setup codes per network address (CORE-START-4), passwords and second
 * factor codes per account and network address (CORE-AUTH-2). After [FREE_ATTEMPTS] wrong attempts, each further
 * attempt has to wait: 30 seconds, then twice as long each time, up to 15 minutes. Where the count is kept (memory or
 * database) is up to the caller.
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
