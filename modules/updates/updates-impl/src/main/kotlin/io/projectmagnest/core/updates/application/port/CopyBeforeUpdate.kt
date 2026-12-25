package io.projectmagnest.core.updates.application.port

import io.projectmagnest.core.updates.domain.CopyFailedException

/** The copy before an update, made by the backup context (CORE-UPD-8). */
fun interface CopyBeforeUpdate {
    /** Returns the copy's id. Throws [CopyFailedException] when it cannot be made. */
    fun make(): String
}
