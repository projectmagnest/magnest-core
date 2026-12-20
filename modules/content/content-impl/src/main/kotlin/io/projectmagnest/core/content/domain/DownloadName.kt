package io.projectmagnest.core.content.domain

import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/**
 * The name of a downloaded file (CORE-ITEM-6): the title, else the name it was uploaded with, else the date it was
 * saved; always with the extension of the format sent. Characters that file systems refuse are replaced.
 */
object DownloadName {
    private const val MAX_BASE_LENGTH = 150
    private val UNSAFE = Regex("""[\\/:*?"<>|\p{Cntrl}]""")
    private val DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd HH.mm.ss").withZone(ZoneOffset.UTC)

    fun of(
        title: String?,
        fileName: String?,
        savedAt: Instant,
        extension: String,
    ): String {
        val base =
            title?.let(::safe)
                ?: fileName?.let { safe(it.substringBeforeLast('.', it)) }
                ?: "Image ${DATE.format(savedAt)}"
        return "${base.take(MAX_BASE_LENGTH).trim()}.$extension"
    }

    private fun safe(text: String): String? =
        text
            .replace(UNSAFE, "_")
            .trim()
            .trim('.')
            .ifBlank { null }
}
