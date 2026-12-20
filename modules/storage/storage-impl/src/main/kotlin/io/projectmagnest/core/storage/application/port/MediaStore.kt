package io.projectmagnest.core.storage.application.port

import io.projectmagnest.core.storage.api.FileContent
import io.projectmagnest.core.storage.api.FileVariant
import io.projectmagnest.core.storage.api.StoredFileId
import java.nio.file.Path
import java.time.Instant

/** Stored files and their previews in the media folder. */
interface MediaStore {
    /** Moves the stored file and its previews into place. */
    fun install(
        id: StoredFileId,
        files: Map<FileVariant, Path>,
    )

    fun open(
        id: StoredFileId,
        variant: FileVariant,
        mimeType: String,
    ): FileContent?

    /** Path of the installed stored file, for processing. */
    fun pathOf(id: StoredFileId): Path

    /** Removes the stored file and its previews. Missing files are ignored. */
    fun delete(id: StoredFileId)

    /** Ids of installed stored files whose files were last changed before [before], in batches of at most [batch]. */
    fun installedFiles(
        before: Instant,
        batch: Int,
    ): Sequence<List<StoredFileId>>
}
