package io.projectmagnest.core.updates.domain

import java.time.Instant
import java.util.UUID

/** One update started with the Update button (CORE-UPD-4 to 6). */
data class UpdateRun(
    val id: UUID,
    val from: String,
    val to: String,
    val startedBy: UUID,
    val startedAt: Instant,
    val state: State,
    val errorCode: String? = null,
    val details: List<String> = emptyList(),
    val copyId: String? = null,
    val finishedAt: Instant? = null,
) {
    enum class State(
        val finished: Boolean,
    ) {
        /** The updater downloads the new image; Magnest keeps running. */
        DOWNLOADING(false),

        /** Magnest makes the copy before the update; changes are refused. */
        COPYING(false),

        /** The updater stops Magnest and starts the new version, or goes back. */
        RESTARTING(false),
        SUCCEEDED(true),
        FAILED(true),
    }

    fun moveTo(state: State) = copy(state = state)

    fun succeed(now: Instant) = copy(state = State.SUCCEEDED, finishedAt = now)

    fun fail(
        code: String,
        now: Instant,
        details: List<String> = emptyList(),
    ) = copy(state = State.FAILED, errorCode = code, details = details, finishedAt = now)

    /** Error codes of a failed run, returned to the web app (`UpdateRun.errorCode` in the API). */
    object Errors {
        const val DOWNLOAD_FAILED = "updates.download-failed"
        const val SWITCH_REFUSED = "updates.switch-refused"
        const val UPDATER_UNREACHABLE = "updates.updater-unreachable"
        const val NOT_STARTED = "updates.not-started"
        const val INTERRUPTED = "updates.interrupted"
    }
}
