package io.projectmagnest.core.backup.domain

import java.time.Instant

/**
 * What a complete copy holds. It is written last, so a copy without it was not finished and is never used.
 *
 * @property databaseUpdate the newest database update (Flyway version) in the copy, null for an empty database.
 */
data class CopyManifest(
    val id: CopyId,
    val version: String,
    val createdAt: Instant,
    val databaseUpdate: String?,
    val files: List<CopyFile>,
) {
    val sizeBytes: Long get() = files.sumOf { it.sizeBytes }

    fun file(name: String): CopyFile? = files.firstOrNull { it.name == name }

    companion object {
        const val DATABASE = "database.dump"
        const val DATA_FOLDER = "data.zip"
    }
}

/** One file of a copy, with its size and SHA-256 (hex), checked before the copy is put back. */
data class CopyFile(
    val name: String,
    val sizeBytes: Long,
    val sha256: String,
)
