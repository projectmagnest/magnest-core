package io.projectmagnest.core.storage.adapter.outbound.file

import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path

/** The folder that holds the media files. Checked when the server starts, so problems show up at once. */
class MediaFolder(
    val path: Path,
) {
    /** Creates the folder if needed and proves that the server can write into it. */
    fun prepare(): MediaFolder {
        try {
            Files.createDirectories(path)
            val probe = Files.createTempFile(path, ".magnest-write-check", ".tmp")
            Files.delete(probe)
        } catch (e: IOException) {
            throw MediaFolderUnavailableException(path, e)
        }
        return this
    }
}

/** The media folder cannot be created or written. The server must not start. */
class MediaFolderUnavailableException(
    val path: Path,
    cause: Throwable,
) : IllegalStateException("The media folder $path cannot be written: ${cause.message}", cause)
