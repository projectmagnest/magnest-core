package io.projectmagnest.core.storage.application.usecase

import io.projectmagnest.core.storage.api.FileUsage
import io.projectmagnest.core.storage.api.StoredFileId
import io.projectmagnest.core.storage.application.port.MediaStore
import io.projectmagnest.core.storage.application.port.StoredFileRepository
import io.projectmagnest.core.storage.application.port.UploadArea
import org.slf4j.LoggerFactory
import java.time.Clock
import java.time.Duration
import java.time.Instant

/**
 * Daily cleanup of the media folder (PRD data model: "a file is removed only when nothing uses it any more"):
 * temporary uploads left behind, files without a row (a crash between writing and recording), and stored files
 * that no item uses any more, a day after they were last saved or reused at the earliest.
 */
class CleanUpStorageUseCase(
    private val uploads: UploadArea,
    private val media: MediaStore,
    private val files: StoredFileRepository,
    private val usage: FileUsage,
    private val clock: Clock,
) {
    fun execute(): Report {
        val now = clock.instant()
        val uploads = uploads.deleteUploadsOlderThan(now.minus(UPLOAD_GRACE))
        val withoutRow = removeFilesWithoutRow(now.minus(UPLOAD_GRACE))
        val unused = removeUnusedFiles(now.minus(UNUSED_GRACE))
        return Report(uploads, withoutRow, unused).also {
            if (it.total > 0) log.info("Storage cleanup removed {}", it)
        }
    }

    private fun removeFilesWithoutRow(before: Instant): Int =
        media.installedFiles(before, BATCH).sumOf { batch ->
            val known = files.existing(batch)
            batch.filterNot { it in known }.onEach(media::delete).size
        }

    private fun removeUnusedFiles(before: Instant): Int {
        var removed = 0
        var after: StoredFileId? = null
        do {
            val batch = files.claimedBefore(before, after, BATCH)
            val used = usage.inUse(batch)
            batch.filterNot { it in used }.forEach { id ->
                // Conditional: a file reused since the batch was read keeps its row and files.
                if (files.deleteIfClaimedBefore(id, before)) {
                    media.delete(id)
                    removed++
                }
            }
            after = batch.lastOrNull()
        } while (batch.size == BATCH)
        return removed
    }

    /** What the cleanup removed. */
    data class Report(
        val temporaryUploads: Int,
        val filesWithoutRow: Int,
        val unusedFiles: Int,
    ) {
        val total: Int get() = temporaryUploads + filesWithoutRow + unusedFiles
    }

    private companion object {
        val UPLOAD_GRACE: Duration = Duration.ofHours(1)
        val UNUSED_GRACE: Duration = Duration.ofDays(1)
        const val BATCH = 500
        val log = LoggerFactory.getLogger(CleanUpStorageUseCase::class.java)
    }
}
