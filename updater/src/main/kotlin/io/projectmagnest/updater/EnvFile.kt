package io.projectmagnest.updater

import java.nio.file.Files
import java.nio.file.Path

/**
 * The admin's `.env` next to `compose.yaml`. The updater reads and changes only the line `MAGNEST_VERSION=`, and
 * keeps every other line, comment and the file's owner as they are.
 */
class EnvFile(
    private val file: Path,
) {
    fun version(): String? =
        lines()
            .lastOrNull { it.trimStart().startsWith("$KEY=") }
            ?.substringAfter("=")
            ?.trim()
            ?.trim('"', '\'')

    fun setVersion(version: String) {
        require(Rules.isVersion(version)) { "Not a version: $version" }
        val lines = lines()
        val index = lines.indexOfLast { it.trimStart().startsWith("$KEY=") }
        val changed =
            if (index >=
                0
            ) {
                lines.toMutableList().apply { set(index, "$KEY=$version") }
            } else {
                lines + "$KEY=$version"
            }
        DurableFile.replace(file, changed.joinToString("\n", postfix = "\n"), sameOwnerAs = file)
    }

    private fun lines(): List<String> = if (Files.exists(file)) Files.readAllLines(file) else emptyList()

    private companion object {
        const val KEY = "MAGNEST_VERSION"
    }
}
