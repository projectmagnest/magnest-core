package io.projectmagnest.core.setup.adapter.outbound.file

import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions

/** Small files in the data folder that only the server's user may read: the secret key and the identity key. */
internal object OwnerOnlyFile {
    /**
     * Writes [text] to [file] unless it exists: a temp file with permissions `600`, then moved into place. Returns
     * `false` if the file appeared in the meantime (another start wrote it); it is never overwritten. Throws
     * `IOException` if the folder cannot be written.
     */
    fun createNew(
        file: Path,
        text: String,
    ): Boolean {
        Files.createDirectories(file.parent)
        val temporary = Files.createTempFile(file.parent, ".${file.fileName}", ".tmp")
        try {
            if (temporary.fileSystem.supportedFileAttributeViews().contains("posix")) {
                Files.setPosixFilePermissions(temporary, PosixFilePermissions.fromString("rw-------"))
            }
            Files.writeString(temporary, text)
            // Without REPLACE_EXISTING (and without ATOMIC_MOVE, which may replace on POSIX), the move fails instead
            // of overwriting a file that appeared in the meantime.
            Files.move(temporary, file)
            return true
        } catch (_: FileAlreadyExistsException) {
            return false
        } finally {
            Files.deleteIfExists(temporary)
        }
    }
}
