package io.projectmagnest.core.storage.application.usecase

import io.projectmagnest.core.storage.api.CompressionDetails
import io.projectmagnest.core.storage.api.CompressionSettings
import io.projectmagnest.core.storage.api.ImageFormat
import io.projectmagnest.core.storage.api.ImageRejectedException
import io.projectmagnest.core.storage.api.ImageRejection
import io.projectmagnest.core.storage.api.ReceivedImage
import io.projectmagnest.core.storage.api.SaveMode
import io.projectmagnest.core.storage.api.StoredImage
import io.projectmagnest.core.storage.application.port.ImageProcessor
import io.projectmagnest.core.storage.application.port.MediaStore
import io.projectmagnest.core.storage.application.port.ProcessingSlots
import io.projectmagnest.core.storage.application.port.StoredFileRepository
import io.projectmagnest.core.storage.application.port.UploadArea
import io.projectmagnest.core.storage.domain.Compression
import io.projectmagnest.core.storage.domain.UnreadableImageException
import java.nio.file.Files
import java.nio.file.Path
import java.time.Clock
import java.util.UUID

/**
 * Stores a received image (CORE-IMG-3, 8, 9, 14): compresses it with the user's settings if asked and worth it, makes
 * the previews and moves everything into place. A file with the same content that is already stored is reused
 * instead (stored once).
 */
class StoreImageUseCase(
    private val uploads: UploadArea,
    media: MediaStore,
    private val processor: ImageProcessor,
    private val slots: ProcessingSlots,
    files: StoredFileRepository,
    clock: Clock,
    private val diskSpace: () -> Unit = {},
    newId: () -> UUID = UUID::randomUUID,
) {
    private val installer = StoreFileUseCase(uploads, media, processor, files, clock, newId)

    /** @throws io.projectmagnest.core.storage.api.DiskFullException when the disk filled up after receiving */
    fun execute(
        image: ReceivedImage,
        mode: SaveMode,
        settings: CompressionSettings,
    ): StoredImage {
        try {
            diskSpace()
            val upload = uploads.upload(image.token) ?: throw ImageRejectedException(ImageRejection.UNREADABLE)
            return slots.run {
                installer.execute(compressIfWorthIt(image, upload, mode, settings) ?: original(image, upload))
            }
        } catch (_: UnreadableImageException) {
            throw ImageRejectedException(ImageRejection.UNREADABLE)
        } finally {
            uploads.deleteUpload(image.token)
        }
    }

    private fun compressIfWorthIt(
        image: ReceivedImage,
        upload: Path,
        mode: SaveMode,
        settings: CompressionSettings,
    ): StoreFileCommand? =
        if (Compression.shouldTry(mode, image.animated)) compressed(image, upload, settings) else null

    /** The upload as WebP with [settings], or `null` when that is not smaller. */
    private fun compressed(
        image: ReceivedImage,
        upload: Path,
        settings: CompressionSettings,
    ): StoreFileCommand? {
        val target = uploads.workFile(image.token, "compressed.webp")
        val (boxWidth, boxHeight) = Compression.targetSize(image.width, image.height, settings)
        val (width, height) = processor.compress(upload, target, boxWidth, boxHeight, settings.quality)
        val size = Files.size(target)
        if (!Compression.keepCompressed(size, image.size)) return null
        val details = CompressionDetails(settings.maxSide, settings.quality, image.width, image.height, image.size)
        return StoreFileCommand(
            image.token,
            target,
            uploads.sha256(target),
            image.sha256,
            size,
            ImageFormat.WEBP,
            width,
            height,
            animated = false,
            compression = details,
        )
    }

    private fun original(
        image: ReceivedImage,
        upload: Path,
    ) = StoreFileCommand(
        image.token,
        upload,
        image.sha256,
        image.sha256,
        image.size,
        image.format,
        image.width,
        image.height,
        image.animated,
        compression = null,
    )
}
