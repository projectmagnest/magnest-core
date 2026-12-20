package io.projectmagnest.core.content.application.usecase

import io.projectmagnest.core.content.application.port.ItemRepository
import io.projectmagnest.core.content.domain.DownloadName
import io.projectmagnest.core.content.domain.ImageItem
import io.projectmagnest.core.content.domain.ItemNotFoundException
import io.projectmagnest.core.content.domain.PreviewNotFoundException
import io.projectmagnest.core.storage.api.ConversionFormat
import io.projectmagnest.core.storage.api.FileContent
import io.projectmagnest.core.storage.api.FileVariant
import io.projectmagnest.core.storage.api.StoredFileId
import io.projectmagnest.core.storage.api.StoredFiles
import java.io.OutputStream
import java.util.UUID

/** A file to download, under the name it gets on the user's device (CORE-ITEM-6). */
sealed interface DownloadResult {
    val name: String

    /** The file as it is stored. */
    data class Stored(
        override val name: String,
        val content: FileContent,
    ) : DownloadResult

    /** Converted while it is written; nothing is stored. */
    data class Converted(
        override val name: String,
        val mimeType: String,
        val writeTo: (OutputStream) -> Unit,
    ) : DownloadResult
}

/**
 * The files of one image of the signed-in user: the stored file (CORE-ITEM-1), previews (CORE-IMG-8, 9) and
 * downloads (CORE-ITEM-6). Content checks the owner; storage only reads the files.
 */
class ItemFilesUseCase(
    private val items: ItemRepository,
    private val files: StoredFiles,
) {
    fun file(
        owner: UUID,
        id: UUID,
    ): FileContent = open(image(owner, id), FileVariant.STORED) ?: throw ItemNotFoundException()

    /** [variant]: one of the previews, not [FileVariant.STORED]. */
    fun preview(
        owner: UUID,
        id: UUID,
        variant: FileVariant,
    ): FileContent {
        require(variant != FileVariant.STORED) { "Not a preview: $variant" }
        return open(image(owner, id), variant) ?: throw PreviewNotFoundException()
    }

    /** [format] `null`: the file as it is stored; otherwise converted (the first frame of an animated image). */
    fun download(
        owner: UUID,
        id: UUID,
        format: ConversionFormat?,
    ): DownloadResult {
        val image = image(owner, id)
        val extension = format?.extension ?: image.file.format.extension
        val name = DownloadName.of(image.title, image.fileName, image.savedAt, extension)
        return if (format == null) {
            DownloadResult.Stored(name, open(image, FileVariant.STORED) ?: throw ItemNotFoundException())
        } else {
            DownloadResult.Converted(name, format.mimeType) { output ->
                files.convert(StoredFileId(image.file.fileId), format, output)
            }
        }
    }

    private fun image(
        owner: UUID,
        id: UUID,
    ): ImageItem = items.findImage(owner, id) ?: throw ItemNotFoundException()

    private fun open(
        image: ImageItem,
        variant: FileVariant,
    ): FileContent? = files.open(StoredFileId(image.file.fileId), variant)
}
