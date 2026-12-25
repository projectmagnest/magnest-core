package io.projectmagnest.core.backup.domain

/**
 * Written by the updater into the copies folder when a new version did not start (CORE-UPD-6): the version it goes
 * back to puts back [copyId] before it starts. Removed only after the copy is back, so a restore cut short by a power
 * loss runs again on the next start.
 */
data class RestoreRequest(
    val copyId: CopyId,
    val version: String,
)
