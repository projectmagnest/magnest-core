package io.projectmagnest.core.setup.adapter.outbound.file

import io.projectmagnest.core.setup.application.port.ServerIdentityStore
import io.projectmagnest.core.setup.domain.InvalidServerIdentityException
import io.projectmagnest.core.setup.domain.ServerIdentityKeyPair
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path

/**
 * Keeps the server's identity key pair in `<data folder>/identity.key` (in Docker: the `magnest-data` volume), next to
 * the secret key. Only the server's user may read the file where the file system supports permissions.
 */
class FileServerIdentityStore(
    dataDir: Path,
) : ServerIdentityStore {
    val file: Path = dataDir.resolve(FILE_NAME)

    override val location: String = file.toAbsolutePath().normalize().toString()

    override fun load(): ServerIdentityKeyPair? {
        if (!Files.exists(file)) return null
        val text =
            try {
                Files.readString(file)
            } catch (e: IOException) {
                throw InvalidServerIdentityException("The identity key file $file cannot be read.", e)
            }
        return ServerIdentityKeyPair.decode(text)
    }

    override fun create(identity: ServerIdentityKeyPair): ServerIdentityKeyPair {
        val written =
            try {
                OwnerOnlyFile.createNew(file, identity.encoded())
            } catch (e: IOException) {
                throw InvalidServerIdentityException("The identity key file $file cannot be written.", e)
            }
        return if (written) identity else checkNotNull(load()) { "The identity key file $file disappeared" }
    }

    companion object {
        const val FILE_NAME = "identity.key"
    }
}
