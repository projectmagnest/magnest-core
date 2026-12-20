package io.projectmagnest.core.storage.adapter.outbound.file

import io.projectmagnest.core.storage.api.FileContent
import io.projectmagnest.core.storage.api.FileVariant
import io.projectmagnest.core.storage.api.StoredFileId
import io.projectmagnest.core.storage.application.port.MediaStore
import io.projectmagnest.core.storage.domain.StorageKeys
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.time.Instant
import java.util.UUID
import kotlin.io.path.isDirectory
import kotlin.io.path.isRegularFile
import kotlin.io.path.name

/** [MediaStore] on the local disk, inside the media folder. Layout: [StorageKeys]. */
class FileMediaStore(
    private val folder: MediaFolder,
) : MediaStore {
    override fun install(
        id: StoredFileId,
        files: Map<FileVariant, Path>,
    ) {
        // The stored file first: the cleanup finds leftovers through it, previews included.
        files.entries.sortedBy { it.key != FileVariant.STORED }.forEach { (variant, source) ->
            val target = pathOf(id, variant)
            Files.createDirectories(target.parent)
            Files.move(source, target, StandardCopyOption.ATOMIC_MOVE)
        }
    }

    override fun open(
        id: StoredFileId,
        variant: FileVariant,
        mimeType: String,
    ): FileContent? {
        val path = pathOf(id, variant).takeIf { it.isRegularFile() } ?: return null
        return FileContent(Files.size(path), mimeType) { Files.newInputStream(path) }
    }

    override fun pathOf(id: StoredFileId): Path = pathOf(id, FileVariant.STORED)

    override fun delete(id: StoredFileId) {
        FileVariant.entries.forEach { Files.deleteIfExists(pathOf(id, it)) }
    }

    override fun installedFiles(
        before: Instant,
        batch: Int,
    ): Sequence<List<StoredFileId>> {
        val files = folder.path.resolve(StorageKeys.FILES)
        if (!files.isDirectory()) return emptySequence()
        val ids =
            Files.walk(files, FILES_DEPTH).use { paths ->
                paths
                    .filter { it.isRegularFile() && Files.getLastModifiedTime(it).toInstant().isBefore(before) }
                    .toList()
                    .mapNotNull { path -> runCatching { StoredFileId(UUID.fromString(path.name)) }.getOrNull() }
            }
        return ids.chunked(batch).asSequence()
    }

    private fun pathOf(
        id: StoredFileId,
        variant: FileVariant,
    ): Path = folder.path.resolve(StorageKeys.of(id, variant))

    private companion object {
        const val FILES_DEPTH = 3
    }
}
