package io.projectmagnest.core.backup.api

import java.time.Instant

/**
 * One complete copy before an update.
 *
 * @property id the folder name in `before-update/`, such as `20261225T120000Z_0.1.0-alpha.2`. The updater names it
 *   when it asks to switch versions, and in the restore request when it goes back.
 * @property version the Magnest version that made it, the only one that may put it back.
 * @property databaseUpdate the newest database update in it (Flyway version), null for an empty database.
 * @property sizeBytes the size of its files.
 */
data class UpdateCopy(
    val id: String,
    val version: String,
    val createdAt: Instant,
    val databaseUpdate: String?,
    val sizeBytes: Long,
)
