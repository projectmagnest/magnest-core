package io.projectmagnest.core.storage.application.usecase

import io.projectmagnest.core.storage.api.CompressionDetails
import io.projectmagnest.core.storage.api.CompressionOutcome
import io.projectmagnest.core.storage.api.CompressionSettings
import io.projectmagnest.core.storage.api.ImageFormat
import io.projectmagnest.core.storage.api.ImageRejectedException
import io.projectmagnest.core.storage.api.ImageRejection
import io.projectmagnest.core.storage.api.StoredFileId
import io.projectmagnest.core.storage.application.port.ImageProcessor
import io.projectmagnest.core.storage.application.port.MediaStore
import io.projectmagnest.core.storage.application.port.ProcessingSlots
import io.projectmagnest.core.storage.application.port.StoredFileRepository
import io.projectmagnest.core.storage.application.port.UploadArea
import io.projectmagnest.core.storage.domain.Compression
import io.projectmagnest.core.storage.domain.ImageHeader
import io.projectmagnest.core.storage.domain.PngAnimation
import io.projectmagnest.core.storage.domain.StoredFile
import io.projectmagnest.core.storage.domain.UnreadableImageException
import java.nio.file.Files
import java.nio.file.Path
import java.time.Clock
import java.util.UUID

/**
 * Compresses an image that is already stored (CORE-COMP-3, 4, 5): writes a new WebP file with its previews and row,
 * keeping the original upload's fingerprint, on the same processing slots as saving. The stored original is only read;
 * the backup's rule that media files are only added or removed holds (PRD backup). Removing it is a separate step,
 * after the caller no longer points to it.
 */
class CompressStoredImageUseCase(
    private val uploads: UploadArea,
    private val media: MediaStore,
    private val processor: ImageProcessor,
    private val slots: ProcessingSlots,
    private val files: StoredFileRepository,
    clock: Clock,
    private val diskSpace: () -> Unit = {},
    newId: () -> UUID = UUID::randomUUID,
    private val newToken: () -> UUID = UUID::randomUUID,
) {
    private val installer = StoreFileUseCase(uploads, media, processor, files, clock, newId)

    /**
     * @throws ImageRejectedException ([ImageRejection.UNREADABLE]) when the stored file cannot be read
     * @throws io.projectmagnest.core.storage.api.DiskFullException when the disk is (nearly) full
     */
    fun execute(
        id: StoredFileId,
        settings: CompressionSettings,
    ): CompressionOutcome {
        val original = files.find(id) ?: throw ImageRejectedException(ImageRejection.UNREADABLE)
        diskSpace()
        val token = newToken()
        try {
            return slots.run { compress(original, settings, token) }
        } catch (_: UnreadableImageException) {
            throw ImageRejectedException(ImageRejection.UNREADABLE)
        } finally {
            uploads.deleteUpload(token)
        }
    }

    private fun compress(
        original: StoredFile,
        settings: CompressionSettings,
        token: UUID,
    ): CompressionOutcome {
        val source = media.pathOf(original.id)
        val format = ImageFormat.entries.first { it.mimeType == original.mimeType }
        val header = processor.inspect(source, format)
        return if (header.frames > 1 || isAnimatedPng(format, source)) {
            CompressionOutcome.Animated
        } else {
            compressStill(original, settings, token, source, header)
        }
    }

    private fun compressStill(
        original: StoredFile,
        settings: CompressionSettings,
        token: UUID,
        source: Path,
        header: ImageHeader,
    ): CompressionOutcome {
        val target = uploads.workFile(token, "compressed.webp")
        val (boxWidth, boxHeight) = Compression.targetSize(header.shownWidth, header.shownHeight, settings)
        val (width, height) = processor.compress(source, target, boxWidth, boxHeight, settings.quality)
        val size = Files.size(target)
        if (!Compression.keepCompressed(size, original.size)) return CompressionOutcome.NotSmaller
        val details =
            CompressionDetails(settings.maxSide, settings.quality, header.shownWidth, header.shownHeight, original.size)
        val new =
            StoreFileCommand(
                token,
                target,
                uploads.sha256(target),
                original.uploadSha256,
                size,
                ImageFormat.WEBP,
                width,
                height,
                animated = false,
                compression = details,
            )
        return CompressionOutcome.Compressed(installer.execute(new))
    }

    private fun isAnimatedPng(
        format: ImageFormat,
        file: Path,
    ): Boolean = format == ImageFormat.PNG && Files.newInputStream(file).buffered().use { PngAnimation.isAnimated(it) }
}
