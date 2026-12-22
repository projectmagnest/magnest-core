package io.projectmagnest.core.storage.application.usecase

import io.projectmagnest.core.storage.api.CompressionDetails
import io.projectmagnest.core.storage.api.FileVariant
import io.projectmagnest.core.storage.api.ImageFormat
import io.projectmagnest.core.storage.api.StoredFileId
import io.projectmagnest.core.storage.api.StoredImage
import io.projectmagnest.core.storage.application.port.ImageProcessor
import io.projectmagnest.core.storage.application.port.MediaStore
import io.projectmagnest.core.storage.application.port.StoredFileRepository
import io.projectmagnest.core.storage.application.port.UploadArea
import io.projectmagnest.core.storage.domain.Previews
import io.projectmagnest.core.storage.domain.StorageKeys
import io.projectmagnest.core.storage.domain.StoredFile
import java.nio.file.Path
import java.time.Clock
import java.util.UUID

/**
 * A file that is about to be stored: the original upload or a compressed version, in a work folder [token].
 *
 * @property uploadSha256 fingerprint of the file as it was uploaded (CORE-IMG-7, CORE-COMP-5)
 */
internal data class StoreFileCommand(
    val token: UUID,
    val file: Path,
    val sha256: String,
    val uploadSha256: String,
    val size: Long,
    val format: ImageFormat,
    val width: Int,
    val height: Int,
    val animated: Boolean,
    val compression: CompressionDetails?,
)

/**
 * Puts a [StoreFileCommand] into storage once (CORE-IMG-3, 8, 9; CORE-COMP-3): a file with the same content that is
 * already stored is reused and claimed; otherwise the previews are made and everything is moved into place, files
 * before the row. A crash in between leaves files without a row, which the daily cleanup removes.
 */
internal class StoreFileUseCase(
    private val uploads: UploadArea,
    private val media: MediaStore,
    private val processor: ImageProcessor,
    private val files: StoredFileRepository,
    private val clock: Clock,
    private val newId: () -> UUID,
) {
    /** Runs on a processing slot. */
    fun execute(new: StoreFileCommand): StoredImage {
        val existing = files.findBySha256(new.sha256)
        return if (existing != null) reuse(existing, new) else install(new)
    }

    private fun install(new: StoreFileCommand): StoredImage {
        val id = StoredFileId(newId())
        val previews =
            Previews.variantsFor(new.format, new.animated).associateWith { variant ->
                uploads.workFile(new.token, "preview-${variant.name.lowercase()}.webp").also {
                    processor.preview(new.file, variant, Previews.widthOf(variant), it)
                }
            }
        media.install(id, previews + (FileVariant.STORED to new.file))
        val now = clock.instant()
        val row =
            StoredFile(
                id = id,
                storageKey = StorageKeys.of(id, FileVariant.STORED),
                sha256 = new.sha256,
                uploadSha256 = new.uploadSha256,
                size = new.size,
                mimeType = new.format.mimeType,
                createdAt = now,
                claimedAt = now,
            )
        return if (files.insert(row)) {
            new.describe(id, new.uploadSha256)
        } else {
            // The same content was stored at the same moment by another upload: use that one.
            media.delete(id)
            reuse(files.findBySha256(new.sha256) ?: error("Stored file ${new.sha256} vanished"), new)
        }
    }

    /** Same bytes as an existing file: describe it as this upload saw it, and claim it so that it is not removed. */
    private fun reuse(
        existing: StoredFile,
        new: StoreFileCommand,
    ): StoredImage {
        files.claim(existing.id, clock.instant())
        return new.copy(size = existing.size).describe(existing.id, existing.uploadSha256)
    }

    private fun StoreFileCommand.describe(
        id: StoredFileId,
        storedUploadSha256: String,
    ) = StoredImage(
        id = id,
        sha256 = sha256,
        uploadSha256 = storedUploadSha256,
        size = size,
        format = format,
        width = width,
        height = height,
        animated = animated,
        animatedPreview = FileVariant.ANIMATED in Previews.variantsFor(format, animated),
        compression = compression,
    )
}
