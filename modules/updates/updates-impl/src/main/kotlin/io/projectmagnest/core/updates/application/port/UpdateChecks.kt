package io.projectmagnest.core.updates.application.port

import io.projectmagnest.core.updates.domain.CheckState
import io.projectmagnest.core.updates.domain.Release
import java.time.Instant
import java.util.UUID

/** The check for new versions in the updates schema: its state, the releases it found and "Later" per admin. */
interface UpdateChecks {
    fun checkState(): CheckState

    fun changeCheckEnabled(enabled: Boolean)

    /** Records a successful check: [releases] replace the ones from before. */
    fun recordCheck(
        at: Instant,
        releases: List<Release>,
    )

    fun recordFailedCheck(at: Instant)

    fun releases(): List<Release>

    fun dismissedVersion(userId: UUID): String?

    fun dismiss(
        userId: UUID,
        version: String,
        at: Instant,
    )
}
