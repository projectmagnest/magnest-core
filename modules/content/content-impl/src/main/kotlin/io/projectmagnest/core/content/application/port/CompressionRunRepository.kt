package io.projectmagnest.core.content.application.port

import io.projectmagnest.core.content.domain.CompressionRun
import io.projectmagnest.core.content.domain.RunItemState
import java.time.Instant
import java.util.UUID

/** Compressing several images in the background (`content.compression_run`, `compression_run_item`, CORE-COMP-4). */
interface CompressionRunRepository {
    /** A new running run of [owner] with [items] in this order, all pending. */
    fun create(
        id: UUID,
        owner: UUID,
        startedAt: Instant,
        items: List<UUID>,
    )

    /** The owner of a run that is still running; `null` if it is finished or gone. */
    fun ownerOfRunning(id: UUID): UUID?

    /** The first pending image of the run, in the order it was selected. */
    fun nextPending(id: UUID): UUID?

    /** Records what happened to a pending image; nothing if it is not pending any more. */
    fun record(
        id: UUID,
        item: UUID,
        state: RunItemState,
        freedBytes: Long,
    )

    /** Sets the end of the run if no image is pending. */
    fun finishIfDone(
        id: UUID,
        at: Instant,
    ): Boolean

    fun find(
        owner: UUID,
        id: UUID,
    ): CompressionRun?

    /** The owner's runs, newest first: running ones and finished ones whose summary was not seen. */
    fun ofOwner(
        owner: UUID,
        limit: Int,
    ): List<CompressionRun>

    /** Removes the owner's finished run; `false` if there is no such run. A running run stays. */
    fun removeFinished(
        owner: UUID,
        id: UUID,
    ): Boolean

    /** Runs that are still running, oldest first (resumed after a restart). */
    fun running(): List<UUID>
}
