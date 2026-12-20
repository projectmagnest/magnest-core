package io.projectmagnest.core.storage.adapter.outbound.file

import io.projectmagnest.core.storage.application.port.UploadArea
import io.projectmagnest.core.storage.domain.StorageKeys
import io.projectmagnest.core.storage.domain.TemporaryUpload
import io.projectmagnest.core.storage.domain.UploadTooLargeException
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.time.Instant
import java.util.HexFormat
import java.util.UUID
import kotlin.io.path.isDirectory
import kotlin.io.path.isRegularFile
import kotlin.io.path.listDirectoryEntries

/**
 * [UploadArea] in `tmp/<token>/` inside the media folder: on the same disk, so that installing a file is an atomic
 * move.
 */
class FileUploadArea(
    private val folder: MediaFolder,
) : UploadArea {
    private val temp: Path get() = folder.path.resolve(StorageKeys.TEMP)

    override fun receive(
        input: InputStream,
        maxBytes: Long,
    ): TemporaryUpload {
        val token = UUID.randomUUID()
        val file = Files.createDirectories(dirOf(token)).resolve(UPLOAD)
        val digest = MessageDigest.getInstance(SHA_256)
        var size = 0L
        Files.newOutputStream(file).use { output ->
            input.forEachBlock { buffer, read ->
                size += read
                // Past the limit the rest is read but not kept, so that the client still receives the answer.
                if (size <= maxBytes) {
                    output.write(buffer, 0, read)
                    digest.update(buffer, 0, read)
                }
            }
        }
        if (size > maxBytes) {
            deleteUpload(token)
            throw UploadTooLargeException()
        }
        return TemporaryUpload(token, file, HexFormat.of().formatHex(digest.digest()), size)
    }

    override fun upload(token: UUID): Path? = dirOf(token).resolve(UPLOAD).takeIf { it.isRegularFile() }

    override fun workFile(
        token: UUID,
        name: String,
    ): Path = Files.createDirectories(dirOf(token)).resolve(name)

    override fun sha256(file: Path): String {
        val digest = MessageDigest.getInstance(SHA_256)
        Files.newInputStream(file).use { input ->
            input.forEachBlock { buffer, read -> digest.update(buffer, 0, read) }
        }
        return HexFormat.of().formatHex(digest.digest())
    }

    override fun deleteUpload(token: UUID) = deleteFolder(dirOf(token))

    override fun deleteUploadsOlderThan(before: Instant): Int {
        if (!temp.isDirectory()) return 0
        return temp
            .listDirectoryEntries()
            .filter { Files.getLastModifiedTime(it).toInstant().isBefore(before) }
            .onEach(::deleteFolder)
            .size
    }

    private fun dirOf(token: UUID): Path = temp.resolve(token.toString())

    private fun deleteFolder(dir: Path) {
        if (!dir.isDirectory()) return
        Files.walk(dir).use { paths -> paths.sorted(Comparator.reverseOrder()).forEach(Files::deleteIfExists) }
    }

    private fun InputStream.forEachBlock(action: (ByteArray, Int) -> Unit) {
        val buffer = ByteArray(BUFFER_SIZE)
        var read = read(buffer)
        while (read >= 0) {
            action(buffer, read)
            read = read(buffer)
        }
    }

    private companion object {
        const val UPLOAD = "upload"
        const val SHA_256 = "SHA-256"
        const val BUFFER_SIZE = 64 * 1024
    }
}
