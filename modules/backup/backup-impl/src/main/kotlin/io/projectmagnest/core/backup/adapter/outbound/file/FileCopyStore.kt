package io.projectmagnest.core.backup.adapter.outbound.file

import io.projectmagnest.core.backup.application.port.CopyStore
import io.projectmagnest.core.backup.application.port.NewCopy
import io.projectmagnest.core.backup.domain.CopyFile
import io.projectmagnest.core.backup.domain.CopyId
import io.projectmagnest.core.backup.domain.CopyManifest
import io.projectmagnest.core.backup.domain.RestoreRequest
import org.slf4j.LoggerFactory
import tools.jackson.databind.json.JsonMapper
import tools.jackson.module.kotlin.KotlinModule
import tools.jackson.module.kotlin.readValue
import java.io.FilterOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import java.security.DigestOutputStream
import java.security.MessageDigest
import java.time.Instant
import java.util.HexFormat
import kotlin.io.path.isDirectory
import kotlin.io.path.name

/**
 * The copies in the `magnest-backups` volume (`magnest.backup.copies-dir`):
 *
 * ```
 * before-update/20261225T120000Z_0.1.0-alpha.2/{database.dump, data.zip, manifest.json}
 * before-update/.unfinished-<id>/      a copy being written, or one cut short
 * restore-request.json                 written by the updater when it goes back
 * ```
 *
 * A copy is written into an `.unfinished-` folder, each file flushed to the disk, then the manifest, and the folder is
 * renamed: a folder with its final name is always complete. The updater reads the manifests and writes the restore
 * request; the format is in modules/backup/docs/update-copies.md.
 */
class FileCopyStore(
    private val root: Path,
) : CopyStore {
    private val copies = root.resolve(BEFORE_UPDATE)
    private val json = JsonMapper.builder().addModule(KotlinModule.Builder().build()).build()

    override fun freeBytes(): Long {
        Files.createDirectories(copies)
        return Files.getFileStore(copies).usableSpace
    }

    override fun complete(): List<CopyManifest> {
        if (!copies.isDirectory()) return emptyList()
        return Files
            .list(copies)
            .use { folders ->
                folders.toList().mapNotNull { CopyId.parseOrNull(it.name)?.let(::manifest) }
            }.sortedByDescending { it.id.value }
    }

    override fun manifest(id: CopyId): CopyManifest? {
        val file = copies.resolve(id.value).resolve(MANIFEST)
        if (!Files.isRegularFile(file)) return null
        return runCatching { json.readValue<ManifestJson>(file.toFile()).toDomain() }
            .onFailure { log.warn("Unreadable manifest of the copy {}: {}", id, it.message) }
            .getOrNull()
            ?.takeIf { it.id == id }
    }

    override fun begin(id: CopyId): NewCopy {
        val folder = copies.resolve(UNFINISHED + id.value)
        folder.toFile().deleteRecursively()
        Files.createDirectories(folder)
        return FileNewCopy(id, folder)
    }

    override fun remove(id: CopyId) {
        copies.resolve(id.value).toFile().deleteRecursively()
        log.info("Removed the copy before an update {}", id)
    }

    override fun removeUnfinished() {
        if (!copies.isDirectory()) return
        Files
            .list(copies)
            .use { folders ->
                folders.filter { it.name.startsWith(UNFINISHED) }.toList()
            }.forEach { it.toFile().deleteRecursively() }
    }

    override fun isIntact(manifest: CopyManifest): Boolean =
        manifest.files.all { file ->
            val path = copies.resolve(manifest.id.value).resolve(file.name)
            Files.isRegularFile(path) && Files.size(path) == file.sizeBytes && DurableFiles.sha256(path) == file.sha256
        }

    override fun open(
        id: CopyId,
        file: String,
    ): InputStream = Files.newInputStream(copies.resolve(id.value).resolve(file))

    override fun restoreRequest(): RestoreRequest? {
        val file = root.resolve(RESTORE_REQUEST)
        if (!Files.isRegularFile(file)) return null
        val request = json.readValue<RestoreRequestJson>(file.toFile())
        return RestoreRequest(CopyId(request.copyId), request.version)
    }

    override fun removeRestoreRequest() {
        Files.deleteIfExists(root.resolve(RESTORE_REQUEST))
    }

    private inner class FileNewCopy(
        private val id: CopyId,
        private val folder: Path,
    ) : NewCopy {
        private var committed = false

        override fun write(
            name: String,
            content: (OutputStream) -> Unit,
        ): CopyFile {
            val file = folder.resolve(name)
            val digest = MessageDigest.getInstance("SHA-256")
            FileChannel.open(file, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE).use { channel ->
                val out =
                    DigestOutputStream(
                        java.nio.channels.Channels
                            .newOutputStream(channel)
                            .buffered(),
                        digest,
                    )
                content(UnclosableOutputStream(out))
                out.flush()
                channel.force(true)
            }
            return CopyFile(name, Files.size(file), HexFormat.of().formatHex(digest.digest()))
        }

        override fun commit(manifest: CopyManifest) {
            val file = folder.resolve(MANIFEST)
            FileChannel.open(file, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE).use { channel ->
                channel.write(java.nio.ByteBuffer.wrap(json.writeValueAsBytes(ManifestJson.of(manifest))))
                channel.force(true)
            }
            Files.move(folder, copies.resolve(id.value), StandardCopyOption.ATOMIC_MOVE)
            DurableFiles.syncFolder(copies)
            committed = true
        }

        override fun close() {
            if (!committed) folder.toFile().deleteRecursively()
        }
    }

    /** Lets a writer flush, but not close the file before its checksum is taken. */
    private class UnclosableOutputStream(
        out: OutputStream,
    ) : FilterOutputStream(out) {
        override fun write(
            b: ByteArray,
            off: Int,
            len: Int,
        ) = out.write(b, off, len)

        override fun close() = flush()
    }

    /** The manifest as JSON; the field names are read by the updater too. */
    private data class ManifestJson(
        val id: String,
        val version: String,
        val createdAt: Instant,
        val databaseUpdate: String?,
        val files: List<FileJson>,
    ) {
        fun toDomain() =
            CopyManifest(
                CopyId(id),
                version,
                createdAt,
                databaseUpdate,
                files.map { CopyFile(it.name, it.size, it.sha256) },
            )

        companion object {
            fun of(manifest: CopyManifest) =
                ManifestJson(
                    manifest.id.value,
                    manifest.version,
                    manifest.createdAt,
                    manifest.databaseUpdate,
                    manifest.files.map { FileJson(it.name, it.sizeBytes, it.sha256) },
                )
        }
    }

    private data class FileJson(
        val name: String,
        val size: Long,
        val sha256: String,
    )

    private data class RestoreRequestJson(
        val copyId: String,
        val version: String,
    )

    companion object {
        const val BEFORE_UPDATE = "before-update"
        const val MANIFEST = "manifest.json"
        const val RESTORE_REQUEST = "restore-request.json"
        private const val UNFINISHED = ".unfinished-"
        private val log = LoggerFactory.getLogger(FileCopyStore::class.java)
    }
}
