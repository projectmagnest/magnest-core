package io.projectmagnest.updater

import java.nio.file.Files
import java.nio.file.Path

/**
 * The admin's `.env` next to `compose.yaml`. The updater reads and changes only the value of `MAGNEST_VERSION=`, and
 * keeps the comment after it, every other line and the file's owner as they are.
 *
 * The value is read as Docker Compose reads it (updater/docs/index.md, checked by `ComposeEnvTest`): in quotes it ends
 * at the closing quote; without quotes it ends at a `#` with a space directly before it. A tab does not start a
 * comment there.
 */
class EnvFile(
    private val file: Path,
) {
    /** Null when there is no such line or its quote is not closed; Compose refuses such a file too. */
    fun version(): String? {
        val text = text()
        val rest = restOfLine(text) ?: return null
        return valueRange(rest.value)?.let { rest.value.substring(it) }
    }

    fun setVersion(version: String) {
        require(Rules.isVersion(version)) { "Not a version: $version" }
        val text = text()
        val rest = restOfLine(text)
        val changed =
            if (rest == null) {
                val separator = if (text.isEmpty() || text.endsWith("\n")) "" else "\n"
                "$text$separator$KEY=$version\n"
            } else {
                val value = valueRange(rest.value) ?: rest.value.indices
                text.replaceRange(rest.range, rest.value.replaceRange(value, version))
            }
        DurableFile.replace(file, changed, sameOwnerAs = file)
    }

    /** What follows `MAGNEST_VERSION=` and spaces on its last line, which is the one that counts for Compose. */
    private fun restOfLine(text: String): MatchGroup? =
        LINE
            .findAll(text)
            .lastOrNull()
            ?.groups
            ?.get(1)

    private fun valueRange(rest: String): IntRange? {
        val quote = rest.firstOrNull()?.takeIf { it == '"' || it == '\'' }
        return if (quote == null) {
            rest.substringBefore(" #").trimEnd().indices
        } else {
            rest.indexOf(quote, startIndex = 1).takeIf { it > 0 }?.let { 1 until it }
        }
    }

    private fun text(): String = if (Files.exists(file)) Files.readString(file) else ""

    private companion object {
        const val KEY = "MAGNEST_VERSION"
        val LINE = Regex("""^[ \t]*$KEY=[ \t]*([^\r\n]*)""", setOf(RegexOption.MULTILINE, RegexOption.UNIX_LINES))
    }
}
