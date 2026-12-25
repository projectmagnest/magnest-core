package io.projectmagnest.core.updates.domain

import java.time.Duration
import java.time.Instant

/** The daily check for new versions (CORE-UPD-1, 2). */
data class CheckState(
    val enabled: Boolean,
    val lastCheckedAt: Instant?,
    val lastCheckFailed: Boolean,
) {
    /** True when the daily check should ask GitHub now. */
    fun isDue(now: Instant): Boolean =
        enabled && (lastCheckedAt == null || Duration.between(lastCheckedAt, now) >= INTERVAL)

    companion object {
        val INTERVAL: Duration = Duration.ofDays(1)
    }
}
