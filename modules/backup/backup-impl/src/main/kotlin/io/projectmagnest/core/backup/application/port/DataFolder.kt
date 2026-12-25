package io.projectmagnest.core.backup.application.port

import java.io.InputStream
import java.io.OutputStream

/** The server's data folder with its keys (`magnest.data-dir`). */
interface DataFolder {
    fun sizeBytes(): Long

    /** Writes all its files to [target]. */
    fun archive(target: OutputStream)

    /**
     * Puts back the files from [source], each one replaced as a whole. Files that are not in the copy stay (a newer
     * version may have added files this version does not know).
     */
    fun restore(source: InputStream)
}
