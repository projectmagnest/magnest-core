package io.projectmagnest.core.storage.application.usecase

import io.projectmagnest.core.storage.api.ImageFormat
import io.projectmagnest.core.storage.api.ImageRejectedException
import io.projectmagnest.core.storage.api.ImageRejection
import io.projectmagnest.core.storage.api.ReceivedImage
import io.projectmagnest.core.storage.application.port.ImageProcessor
import io.projectmagnest.core.storage.application.port.ProcessingSlots
import io.projectmagnest.core.storage.application.port.UploadArea
import io.projectmagnest.core.storage.domain.ImageHeader
import io.projectmagnest.core.storage.domain.ImageLimits
import io.projectmagnest.core.storage.domain.ImageSniffer
import io.projectmagnest.core.storage.domain.PngAnimation
import io.projectmagnest.core.storage.domain.SniffedFormat
import io.projectmagnest.core.storage.domain.TemporaryUpload
import io.projectmagnest.core.storage.domain.UnreadableImageException
import io.projectmagnest.core.storage.domain.UploadTooLargeException
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.Path

/**
 * Receives an uploaded image and checks it before anything is decided (CORE-IMG-4, 5): size limit while streaming,
 * the format from its content, the pixel limit from the header, before anything is unpacked.
 */
class ReceiveImageUseCase(
    private val uploads: UploadArea,
    private val processor: ImageProcessor,
    private val slots: ProcessingSlots,
    private val limits: () -> ImageLimits,
    private val diskSpace: () -> Unit = {},
) {
    fun execute(input: InputStream): ReceivedImage {
        diskSpace()
        val currentLimits = limits()
        val upload = receive(input, currentLimits.maxFileSize)
        try {
            return check(upload, currentLimits)
        } catch (e: ImageRejectedException) {
            uploads.deleteUpload(upload.token)
            throw e
        }
    }

    private fun receive(
        input: InputStream,
        maxBytes: Long,
    ): TemporaryUpload =
        try {
            uploads.receive(input, maxBytes)
        } catch (_: UploadTooLargeException) {
            throw ImageRejectedException(ImageRejection.TOO_LARGE)
        }

    private fun check(
        upload: TemporaryUpload,
        limits: ImageLimits,
    ): ReceivedImage {
        val sniffed = sniff(upload.path)
        val header = inspect(upload.path, sniffed.format)
        limits.checkPixels(header.width, header.height)
        return ReceivedImage(
            token = upload.token,
            sha256 = upload.sha256,
            size = upload.size,
            format = sniffed.format,
            width = header.shownWidth,
            height = header.shownHeight,
            animated = header.frames > 1 || sniffed.animatedSequence || isAnimatedPng(sniffed.format, upload.path),
        )
    }

    private fun sniff(file: Path): SniffedFormat.Supported {
        val header = Files.newInputStream(file).use { it.readNBytes(ImageSniffer.HEADER_SIZE) }
        return when (val sniffed = ImageSniffer.sniff(header)) {
            is SniffedFormat.Supported -> sniffed
            SniffedFormat.Heic -> throw ImageRejectedException(ImageRejection.HEIC)
            SniffedFormat.Unsupported -> throw ImageRejectedException(ImageRejection.UNSUPPORTED)
        }
    }

    private fun inspect(
        file: Path,
        format: ImageFormat,
    ): ImageHeader =
        try {
            slots.run { processor.inspect(file, format) }
        } catch (_: UnreadableImageException) {
            throw ImageRejectedException(ImageRejection.UNREADABLE)
        }

    private fun isAnimatedPng(
        format: ImageFormat,
        file: Path,
    ): Boolean = format == ImageFormat.PNG && Files.newInputStream(file).buffered().use { PngAnimation.isAnimated(it) }
}
