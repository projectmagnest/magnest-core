package io.projectmagnest.core.updates.api

/**
 * Whether Magnest is being updated (CORE-UPD-5). Other contexts need nothing from updates today; this is the
 * context's one promise, kept small: while [changesRefused] is true, the copy before the update is being made and
 * every change is answered with 503 `updates.update-in-progress`.
 */
fun interface UpdateInProgress {
    fun changesRefused(): Boolean
}
