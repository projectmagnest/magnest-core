package io.projectmagnest.core.storage.domain

import io.projectmagnest.core.storage.api.FileVariant
import io.projectmagnest.core.storage.api.StoredFileId

/**
 * Where files live inside the media folder (PRD backend "Image files"): named by the stored file's id, never by the
 * original name, spread over two levels of subfolders so that no folder becomes huge.
 *
 * `files/3f/a2/3fa2…-…` for the stored file, `previews/3f/a2/3fa2…-s.webp` (`-m`, `-a`) for its previews.
 */
object StorageKeys {
    const val FILES = "files"
    const val PREVIEWS = "previews"
    const val TEMP = "tmp"

    fun of(
        id: StoredFileId,
        variant: FileVariant,
    ): String {
        val name = id.value.toString()
        val folders = "${name.substring(0, 2)}/${name.substring(2, 4)}"
        return when (variant) {
            FileVariant.STORED -> "$FILES/$folders/$name"
            FileVariant.SMALL -> "$PREVIEWS/$folders/$name-s.webp"
            FileVariant.MEDIUM -> "$PREVIEWS/$folders/$name-m.webp"
            FileVariant.ANIMATED -> "$PREVIEWS/$folders/$name-a.webp"
        }
    }
}
