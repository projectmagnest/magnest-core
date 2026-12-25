package io.projectmagnest.core.updates.domain

import java.util.UUID

/** What the updater reports about the request it handles or handled last. */
data class UpdaterStatus(
    val phase: Phase,
    val runId: UUID?,
    val errorCode: String? = null,
    val details: List<String> = emptyList(),
) {
    enum class Phase {
        IDLE,
        DOWNLOADING,
        DOWNLOADED,

        /** Download or switch refused or failed before anything changed. */
        FAILED,
        SWITCHING,
        WAITING,
        SUCCEEDED,
        ROLLING_BACK,

        /** The new version did not start; the old one runs again with the copy. */
        ROLLED_BACK,

        /** Neither the new nor the old version started. */
        NOT_BACK,

        /** The updater stopped in the middle of a download; nothing changed. */
        INTERRUPTED,
    }
}
