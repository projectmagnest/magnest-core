package io.projectmagnest.core.content.application.usecase

import io.projectmagnest.core.content.application.port.CompressionRepository
import io.projectmagnest.core.content.application.port.ItemRepository
import io.projectmagnest.core.content.application.port.SaveSettingsSource
import io.projectmagnest.core.content.domain.CompressionInfo
import io.projectmagnest.core.content.domain.CompressionNotSmallerException
import io.projectmagnest.core.content.domain.CompressionRules
import io.projectmagnest.core.content.domain.ImageAlreadyCompressedException
import io.projectmagnest.core.content.domain.ImageAnimatedException
import io.projectmagnest.core.content.domain.ImageFile
import io.projectmagnest.core.content.domain.ImageItem
import io.projectmagnest.core.content.domain.ImageKind
import io.projectmagnest.core.content.domain.ItemNotFoundException
import io.projectmagnest.core.storage.api.CompressionOutcome
import io.projectmagnest.core.storage.api.CompressionSettings
import io.projectmagnest.core.storage.api.StoredFileId
import io.projectmagnest.core.storage.api.StoredFiles
import io.projectmagnest.core.storage.api.StoredImage
import java.util.UUID

/**
 * Compresses a saved image with the owner's current settings (CORE-COMP-3, 4, 5), in three steps that never lose the
 * original: storage writes the new file (the original untouched), one statement points the image to it, and only then
 * the original is released, which removes it if nothing else uses it. A crash before the second step leaves the image
 * on its original and a new file nothing uses, which storage's cleanup removes; after it, an original nothing uses,
 * which the cleanup removes too. Not in one transaction: processing takes seconds.
 */
class CompressImageUseCase(
    private val items: ItemRepository,
    private val compression: CompressionRepository,
    private val files: StoredFiles,
    private val settings: SaveSettingsSource,
) {
    /** One image from the item view; refuses with a reason when nothing can be done. */
    fun execute(
        owner: UUID,
        id: UUID,
    ): CompressImageResult =
        when (val attempt = attempt(owner, id)) {
            is CompressionAttemptResult.Compressed -> CompressImageResult(attempt.image, attempt.freedBytes)
            CompressionAttemptResult.NotFound -> throw ItemNotFoundException()
            CompressionAttemptResult.Animated -> throw ImageAnimatedException()
            CompressionAttemptResult.AlreadyCompressed -> throw ImageAlreadyCompressedException()
            CompressionAttemptResult.NotSmaller -> throw CompressionNotSmallerException()
        }

    /**
     * One image, also of a run: [CompressionAttemptResult] says what happened. A file that would not get smaller
     * hides the suggestion ("Keep original"), so that it is not offered again and again.
     *
     * @throws io.projectmagnest.core.storage.api.ImageRejectedException when the stored file cannot be read
     */
    fun attempt(
        owner: UUID,
        id: UUID,
    ): CompressionAttemptResult {
        val image = items.findImage(owner, id)
        return when {
            image == null -> CompressionAttemptResult.NotFound
            image.file.animated -> CompressionAttemptResult.Animated
            !CompressionRules.canCompress(image.file) -> CompressionAttemptResult.AlreadyCompressed
            else -> compress(owner, image)
        }
    }

    private fun compress(
        owner: UUID,
        image: ImageItem,
    ): CompressionAttemptResult {
        val id = image.id
        val own = settings.of(owner)
        val oldFile = image.file.fileId
        return when (
            val outcome =
                files.compress(
                    StoredFileId(oldFile),
                    CompressionSettings(own.maxSide, own.quality),
                )
        ) {
            CompressionOutcome.Animated -> {
                CompressionAttemptResult.Animated
            }

            CompressionOutcome.NotSmaller -> {
                compression.keepOriginal(owner, id)
                CompressionAttemptResult.NotSmaller
            }

            is CompressionOutcome.Compressed -> {
                val newFile = outcome.image.toFile()
                if (!compression.replaceFile(owner, id, oldFile, newFile)) {
                    // Moved to the trash, deleted or compressed meanwhile; the new file is removed once unused.
                    CompressionAttemptResult.NotFound
                } else {
                    // Net space: the original removed, less the new file; nothing while the original stays.
                    val released = files.releaseReplaced(StoredFileId(oldFile))
                    val freed = if (released == 0L) 0L else (released - newFile.size).coerceAtLeast(0)
                    CompressionAttemptResult.Compressed(image.copy(file = newFile), freed)
                }
            }
        }
    }

    private fun StoredImage.toFile() =
        ImageFile(
            fileId = id.value,
            format = ImageKind.valueOf(format.name),
            width = width,
            height = height,
            size = size,
            animated = animated,
            animatedPreview = animatedPreview,
            compression =
                compression?.let {
                    CompressionInfo(it.maxSide, it.quality, it.originalWidth, it.originalHeight, it.originalSize)
                },
        )
}

/** The compressed image and the space really freed (net): 0 while another image still uses the original. */
data class CompressImageResult(
    val image: ImageItem,
    val freedBytes: Long,
)

/** What compressing one image did. */
sealed interface CompressionAttemptResult {
    data class Compressed(
        val image: ImageItem,
        val freedBytes: Long,
    ) : CompressionAttemptResult

    /** Not the owner's, in the trash, deleted, or changed meanwhile. */
    data object NotFound : CompressionAttemptResult

    data object Animated : CompressionAttemptResult

    data object AlreadyCompressed : CompressionAttemptResult

    data object NotSmaller : CompressionAttemptResult
}
