package io.projectmagnest.core.setup.adapter.outbound.file

import io.projectmagnest.core.setup.application.port.SecretKeyStore
import io.projectmagnest.core.setup.domain.InvalidSecretKeyException
import io.projectmagnest.core.setup.domain.ServerSecretKey
import java.io.IOException
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions

/**
 * Keeps the secret key in `<data folder>/secret.key` (in Docker: the `magnest-data` volume). Only the server's
 * user may read the file where the file system supports permissions.
 */
class FileSecretKeyStore(
    dataDir: Path,
) : SecretKeyStore {
    val file: Path = dataDir.resolve(FILE_NAME)

    override val location: String = file.toAbsolutePath().normalize().toString()

    override fun load(): ServerSecretKey? {
        if (!Files.exists(file)) return null
        val text =
            try {
                Files.readString(file)
            } catch (e: IOException) {
                throw InvalidSecretKeyException("The secret key file $file cannot be read.", e)
            }
        return ServerSecretKey.decode(text)
    }

    override fun create(key: ServerSecretKey): ServerSecretKey {
        try {
            Files.createDirectories(file.parent)
            val temporary = Files.createTempFile(file.parent, ".secret", ".tmp")
            try {
                restrictToOwner(temporary)
                Files.writeString(temporary, key.encoded())
                // Without REPLACE_EXISTING (and without ATOMIC_MOVE, which may replace on POSIX), the move fails
                // instead of overwriting a key that appeared in the meantime.
                Files.move(temporary, file)
            } finally {
                Files.deleteIfExists(temporary)
            }
        } catch (e: FileAlreadyExistsException) {
            return checkNotNull(load()) { "The secret key file $file disappeared: ${e.message}" }
        } catch (e: IOException) {
            throw InvalidSecretKeyException("The secret key file $file cannot be written.", e)
        }
        return key
    }

    private fun restrictToOwner(path: Path) {
        if (path.fileSystem.supportedFileAttributeViews().contains("posix")) {
            Files.setPosixFilePermissions(path, PosixFilePermissions.fromString("rw-------"))
        }
    }

    companion object {
        const val FILE_NAME = "secret.key"
    }
}
