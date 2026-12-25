package io.projectmagnest.core.backup.adapter.outbound.file

import io.projectmagnest.core.backup.application.port.DataFolder
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.PosixFilePermissions
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlin.io.path.isRegularFile
import kotlin.io.path.name

/**
 * The data folder as a ZIP file. Putting it back unpacks into a temporary folder inside the data folder first, then
 * moves each file into place, so a file is either the old or the copied one, never half of each. Restored files are
 * readable by the server's user only, like the keys it writes itself.
 */
class ZipDataFolder(
    private val folder: Path,
) : DataFolder {
    override fun sizeBytes(): Long = files().sumOf { Files.size(it) }

    override fun archive(target: OutputStream) {
        val zip = ZipOutputStream(target)
        files().forEach { file ->
            zip.putNextEntry(ZipEntry(folder.relativize(file).joinToString("/")))
            Files.copy(file, zip)
            zip.closeEntry()
        }
        zip.finish()
    }

    override fun restore(source: InputStream) {
        Files.createDirectories(folder)
        val unpacked = Files.createTempDirectory(folder, TEMPORARY_PREFIX)
        try {
            val names = unpack(source, unpacked)
            names.forEach { name ->
                val target = folder.resolve(name)
                Files.createDirectories(target.parent)
                Files.move(
                    unpacked.resolve(name),
                    target,
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE,
                )
            }
        } finally {
            unpacked.toFile().deleteRecursively()
        }
    }

    private fun unpack(
        source: InputStream,
        into: Path,
    ): List<String> {
        val names = mutableListOf<String>()
        val zip = ZipInputStream(source)
        generateSequence { zip.nextEntry }.filterNot { it.isDirectory }.forEach { entry ->
            val target = into.resolve(entry.name).normalize()
            if (!target.startsWith(into) ||
                target == into
            ) {
                throw IOException("Unexpected file in the copy: ${entry.name}")
            }
            Files.createDirectories(target.parent)
            Files.copy(zip, target)
            ownerOnly(target)
            names += into.relativize(target).toString()
        }
        return names
    }

    private fun ownerOnly(file: Path) {
        if (file.fileSystem.supportedFileAttributeViews().contains("posix")) {
            Files.setPosixFilePermissions(file, PosixFilePermissions.fromString("rw-------"))
        }
    }

    /** Regular files, without what an interrupted restore or a key store's temporary file left behind. */
    private fun files(): List<Path> {
        if (!Files.isDirectory(folder)) return emptyList()
        return Files.walk(folder).use { paths ->
            paths
                .filter { it.isRegularFile() }
                .filter { path -> folder.relativize(path).none { it.name.startsWith(TEMPORARY_PREFIX) } }
                .filter { !it.name.endsWith(".tmp") }
                .sorted()
                .toList()
        }
    }

    private companion object {
        const val TEMPORARY_PREFIX = ".restore-"
    }
}
