package io.projectmagnest.core.content.application.port

import io.projectmagnest.core.content.domain.ImageFile
import io.projectmagnest.core.content.domain.ImageItem
import java.util.UUID

/** How images are stored, and pointing an image to its compressed file (CORE-COMP-1 to 5). */
interface CompressionRepository {
    /** The owner's images among [ids] that are not in the trash, in no particular order. */
    fun imagesOf(
        owner: UUID,
        ids: Collection<UUID>,
    ): List<ImageItem>

    /** Which of [files] more than one item points to (any owner, items in the trash included). */
    fun sharedFiles(files: Collection<UUID>): Set<UUID>

    /** Notes "Keep original" for the owner's image [id] (CORE-COMP-2); `false` if there is no such image. */
    fun keepOriginal(
        owner: UUID,
        id: UUID,
    ): Boolean

    /**
     * Points the owner's image [id] to [newFile] in one statement, only if it still points to [oldFile], is still an
     * original and is not in the trash; title, description, collections, source and date saved stay. `false` when the
     * image changed meanwhile, so the caller leaves it alone.
     */
    fun replaceFile(
        owner: UUID,
        id: UUID,
        oldFile: UUID,
        newFile: ImageFile,
    ): Boolean

    /** Up to [limit] images saved before compression was recorded: item id to file id. */
    fun withUnknownStorage(limit: Int): Map<UUID, UUID>

    /** Records how those images are stored: [compressed] with the settings of that time, the rest as originals. */
    fun recordStorage(
        items: Collection<UUID>,
        compressed: Set<UUID>,
    )
}
