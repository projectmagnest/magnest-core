package io.projectmagnest.core.backup.application.usecase

import io.projectmagnest.core.backup.api.UpdateCopyFailedException
import io.projectmagnest.core.backup.application.port.CopyStore
import io.projectmagnest.core.backup.application.port.DataFolder
import io.projectmagnest.core.backup.application.port.DatabaseCopier
import io.projectmagnest.core.backup.domain.CopyId
import io.projectmagnest.core.backup.domain.CopyManifest
import io.projectmagnest.core.backup.domain.CopyRules
import org.slf4j.LoggerFactory
import java.io.IOException
import java.time.Clock

/**
 * Makes the copy before an update (CORE-UPD-8): the database and the data folder with the keys, into a new folder
 * that becomes complete only when its manifest is written. Refuses when the disk has too little room, removes what a
 * failed copy wrote, and keeps the newest [keep] copies.
 */
class MakeUpdateCopyUseCase(
    private val database: DatabaseCopier,
    private val dataFolder: DataFolder,
    private val store: CopyStore,
    private val clock: Clock,
    private val serverVersion: String,
    private val keep: Int,
) {
    fun execute(): CopyManifest {
        store.removeUnfinished()
        val required = CopyRules.requiredBytes(database.sizeBytes(), dataFolder.sizeBytes())
        checkSpace(required)
        val createdAt = clock.instant()
        val id = CopyId.of(createdAt, serverVersion)
        val manifest =
            try {
                store.begin(id).use { copy ->
                    val databaseFile = copy.write(CopyManifest.DATABASE, database::dump)
                    val dataFile = copy.write(CopyManifest.DATA_FOLDER, dataFolder::archive)
                    CopyManifest(id, serverVersion, createdAt, database.newestUpdate(), listOf(databaseFile, dataFile))
                        .also(copy::commit)
                }
            } catch (e: IOException) {
                // The disk may have filled up while writing: say so rather than "failed".
                checkSpace(required, e)
                throw UpdateCopyFailedException(
                    UpdateCopyFailedException.FAILED,
                    "The copy could not be made.",
                    cause = e,
                )
            }
        CopyRules.toRemove(store.complete(), keep).forEach(store::remove)
        log.info("Made the copy before an update {} ({} bytes)", id, manifest.sizeBytes)
        return manifest
    }

    private fun checkSpace(
        required: Long,
        cause: Throwable? = null,
    ) {
        val free = store.freeBytes()
        if (free < required) {
            throw UpdateCopyFailedException(
                UpdateCopyFailedException.NOT_ENOUGH_SPACE,
                "Not enough free space for the copy before the update: $required bytes needed, $free free.",
                requiredBytes = required,
                freeBytes = free,
                cause = cause,
            )
        }
    }

    private companion object {
        private val log = LoggerFactory.getLogger(MakeUpdateCopyUseCase::class.java)
    }
}
