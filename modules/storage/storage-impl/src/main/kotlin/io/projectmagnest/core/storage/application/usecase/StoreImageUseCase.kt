package io.projectmagnest.core.storage.application.usecase

import io.projectmagnest.core.storage.api.FileVariant
import io.projectmagnest.core.storage.api.ImageFormat
import io.projectmagnest.core.storage.api.ImageRejectedException
import io.projectmagnest.core.storage.api.ImageRejection
import io.projectmagnest.core.storage.api.ReceivedImage
import io.projectmagnest.core.storage.api.SaveMode
import io.projectmagnest.core.storage.api.StoredFileId
import io.projectmagnest.core.storage.api.StoredImage
import io.projectmagnest.core.storage.application.port.ImageProcessor
import io.projectmagnest.core.storage.application.port.MediaStore
import io.projectmagnest.core.storage.application.port.ProcessingSlots
import io.projectmagnest.core.storage.application.port.StoredFileRepository
import io.projectmagnest.core.storage.application.port.UploadArea
import io.projectmagnest.core.storage.domain.Compression
import io.projectmagnest.core.storage.domain.Previews
import io.projectmagnest.core.storage.domain.StorageKeys
import io.projectmagnest.core.storage.domain.StoredFile
import io.projectmagnest.core.storage.domain.UnreadableImageException
import java.nio.file.Files
import java.nio.file.Path
import java.time.Clock
import java.util.UUID

/**
 * Stores a received image (CORE-IMG-3, 8, 9): compresses it if asked and worth it, makes the previews and moves
 * everything into place. A file with the same content that is already stored is reused instead (stored once).
 *
 * Files are written before the row; a crash in between leaves files without a row, which the daily cleanup removes.
 */
class StoreImageUseCase(
    private val uploads: UploadArea,
    private val media: MediaStore,
    private val processor: ImageProcessor,
    private val slots: ProcessingSlots,
    private val files: StoredFileRepository,
    private val clock: Clock,
    private val diskSpace: () -> Unit = {},
    private val newId: () -> UUID = UUID::randomUUID,
) {
    /** @throws io.projectmagnest.core.storage.api.DiskFullException when the disk filled up after receiving */
    fun execute(
        image: ReceivedImage,
        mode: SaveMode,
    ): StoredImage {
        try {
            diskSpace()
            val upload = uploads.upload(image.token) ?: throw ImageRejectedException(ImageRejection.UNREADABLE)
            return slots.run { store(image, upload, mode) }
        } catch (_: UnreadableImageException) {
            throw ImageRejectedException(ImageRejection.UNREADABLE)
        } finally {
            uploads.deleteUpload(image.token)
        }
    }

    private fun store(
        image: ReceivedImage,
        upload: Path,
        mode: SaveMode,
    ): StoredImage {
        val result = compressIfWorthIt(image, upload, mode) ?: original(image, upload)
        val existing = files.findBySha256(result.sha256)
        return if (existing != null) reuse(existing, result, image) else install(image, result)
    }

    private fun install(
        image: ReceivedImage,
        result: Result,
    ): StoredImage {
        val id = StoredFileId(newId())
        val previews =
            Previews.variantsFor(result.format, image.animated).associateWith { variant ->
                uploads.workFile(image.token, "preview-${variant.name.lowercase()}.webp").also {
                    processor.preview(result.file, variant, Previews.widthOf(variant), it)
                }
            }
        media.install(id, previews + (FileVariant.STORED to result.file))
        val now = clock.instant()
        val row =
            StoredFile(
                id = id,
                storageKey = StorageKeys.of(id, FileVariant.STORED),
                sha256 = result.sha256,
                uploadSha256 = image.sha256,
                size = result.size,
                mimeType = result.format.mimeType,
                createdAt = now,
                claimedAt = now,
            )
        return if (files.insert(row)) {
            result.toStoredImage(id, image)
        } else {
            // The same content was stored at the same moment by another upload: use that one.
            media.delete(id)
            reuse(files.findBySha256(result.sha256) ?: error("Stored file ${result.sha256} vanished"), result, image)
        }
    }

    private fun compressIfWorthIt(
        image: ReceivedImage,
        upload: Path,
        mode: SaveMode,
    ): Result? {
        if (!Compression.shouldTry(mode, image.animated)) return null
        val target = uploads.workFile(image.token, "compressed.webp")
        val (width, height) = processor.compress(upload, target, Compression.MAX_SIDE, Compression.QUALITY)
        val size = Files.size(target)
        return Result(target, uploads.sha256(target), size, ImageFormat.WEBP, width, height)
            .takeIf { Compression.keepCompressed(size, image.size) }
    }

    private fun original(
        image: ReceivedImage,
        upload: Path,
    ) = Result(upload, image.sha256, image.size, image.format, image.width, image.height)

    /** Same bytes as an existing file: describe it as this upload saw it, and claim it so that it is not removed. */
    private fun reuse(
        existing: StoredFile,
        result: Result,
        image: ReceivedImage,
    ): StoredImage {
        files.claim(existing.id, clock.instant())
        return StoredImage(
            id = existing.id,
            sha256 = existing.sha256,
            uploadSha256 = existing.uploadSha256,
            size = existing.size,
            format = result.format,
            width = result.width,
            height = result.height,
            animated = image.animated,
            animatedPreview = hasAnimatedPreview(result.format, image.animated),
        )
    }

    /** The file that will be stored: the original or its compressed version. */
    private data class Result(
        val file: Path,
        val sha256: String,
        val size: Long,
        val format: ImageFormat,
        val width: Int,
        val height: Int,
    ) {
        fun toStoredImage(
            id: StoredFileId,
            image: ReceivedImage,
        ) = StoredImage(
            id,
            sha256,
            image.sha256,
            size,
            format,
            width,
            height,
            image.animated,
            hasAnimatedPreview(format, image.animated),
        )
    }
}

private fun hasAnimatedPreview(
    format: ImageFormat,
    animated: Boolean,
) = FileVariant.ANIMATED in Previews.variantsFor(format, animated)
