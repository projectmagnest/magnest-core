package io.projectmagnest.core.storage.application.usecase

import io.projectmagnest.core.storage.api.ConversionFormat
import io.projectmagnest.core.storage.api.FileContent
import io.projectmagnest.core.storage.api.FileVariant
import io.projectmagnest.core.storage.api.StoredFileId
import io.projectmagnest.core.storage.application.port.ImageProcessor
import io.projectmagnest.core.storage.application.port.MediaStore
import io.projectmagnest.core.storage.application.port.ProcessingSlots
import io.projectmagnest.core.storage.application.port.StoredFileRepository
import java.io.OutputStream

/** Reading stored files: by fingerprint (duplicates, CORE-IMG-7), as files and previews, converted for download. */
class StoredFilesUseCase(
    private val media: MediaStore,
    private val files: StoredFileRepository,
    private val processor: ImageProcessor,
    private val slots: ProcessingSlots,
) {
    fun findByFingerprint(sha256: String): Set<StoredFileId> = files.findByFingerprint(sha256.lowercase())

    fun open(
        id: StoredFileId,
        variant: FileVariant,
    ): FileContent? {
        val file = files.find(id) ?: return null
        val mimeType = if (variant == FileVariant.STORED) file.mimeType else PREVIEW_MIME_TYPE
        return media.open(id, variant, mimeType)
    }

    fun convert(
        id: StoredFileId,
        format: ConversionFormat,
        output: OutputStream,
    ) {
        requireNotNull(files.find(id)) { "No stored file $id" }
        slots.run { processor.convert(media.pathOf(id), format, output) }
    }

    /** Which of [ids] hold other bytes than were uploaded: compressed (for images saved before API 1.2.0). */
    fun compressed(ids: Collection<StoredFileId>): Set<StoredFileId> = files.compressed(ids)

    private companion object {
        const val PREVIEW_MIME_TYPE = "image/webp"
    }
}
