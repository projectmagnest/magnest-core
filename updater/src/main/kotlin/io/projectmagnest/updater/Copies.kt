package io.projectmagnest.updater

import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest

/**
 * The copies Magnest makes before an update, in the volume `magnest-backups` (modules/backup/docs/update-copies.md).
 * The updater only reads them, and writes the restore request that makes the old version restore one at start.
 */
class Copies(
    private val root: Path,
) {
    /** Null when the copy [copyId] of [version] is complete and unchanged, else why not. */
    fun problem(
        copyId: String,
        version: String,
    ): String? {
        val dir = root.resolve(BEFORE_UPDATE).resolve(copyId)
        val manifest = dir.resolve("manifest.json")
        return when {
            !Rules.isCopyId(copyId) -> {
                "not a copy id"
            }

            !Files.isRegularFile(manifest) -> {
                "no copy $copyId"
            }

            else -> {
                runCatching { check(Json.parse(Files.readString(manifest)).asObject(), dir, copyId, version) }
                    .getOrElse { "the copy's manifest cannot be read: ${it.message}" }
            }
        }
    }

    private fun check(
        manifest: Map<String, Any?>,
        dir: Path,
        copyId: String,
        version: String,
    ): String? {
        val files = (manifest["files"] as? List<*>)?.map { it.asObject() }.orEmpty()
        return when {
            manifest.string("id") != copyId -> "the manifest names another copy"
            manifest.string("version") != version -> "the copy is of ${manifest.string("version")}, not $version"
            files.map { it.string("name") }.toSet() != REQUIRED -> "the copy does not list its files"
            else -> files.firstNotNullOfOrNull { fileProblem(dir, it) }
        }
    }

    private fun fileProblem(
        dir: Path,
        entry: Map<String, Any?>,
    ): String? {
        val name = entry.string("name") ?: return "a file without a name"
        val file = dir.resolve(name)
        return when {
            !Files.isRegularFile(file) -> "$name is missing"
            Files.size(file).toString() != entry["size"]?.toString() -> "$name has another size"
            sha256(file) != entry.string("sha256") -> "$name has changed"
            else -> null
        }
    }

    /** Asks the old version to restore [copyId] before it updates its database (CORE-UPD-6). */
    fun requestRestore(
        copyId: String,
        version: String,
    ) {
        val request = root.resolve(RESTORE_REQUEST)
        DurableFile.replace(request, Json.write(mapOf("copyId" to copyId, "version" to version)), sameOwnerAs = root)
    }

    private fun sha256(file: Path): String {
        val digest = MessageDigest.getInstance("SHA-256")
        Files.newInputStream(file).use { input ->
            val buffer = ByteArray(BUFFER)
            generateSequence { input.read(buffer).takeIf { it >= 0 } }.forEach { digest.update(buffer, 0, it) }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private companion object {
        const val BEFORE_UPDATE = "before-update"
        const val RESTORE_REQUEST = "restore-request.json"
        const val BUFFER = 1 shl 16
        val REQUIRED = setOf("database.dump", "data.zip")
    }
}
