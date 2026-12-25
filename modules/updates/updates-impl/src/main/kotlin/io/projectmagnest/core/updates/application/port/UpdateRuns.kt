package io.projectmagnest.core.updates.application.port

import io.projectmagnest.core.updates.domain.UpdateRun

/** The runs of the Update button in the updates schema. */
interface UpdateRuns {
    /** Inserts a new run; false when another one is not finished (the database allows only one). */
    fun insertRun(run: UpdateRun): Boolean

    fun saveRun(run: UpdateRun)

    fun unfinishedRun(): UpdateRun?

    fun latestRun(): UpdateRun?
}
