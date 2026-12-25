package io.projectmagnest.core.updates.domain

/**
 * The parts of a release's notes that the Update dialog shows (CORE-UPD-3), read from the format the Release
 * workflow writes (scripts/release/release-notes.sh and GitHub's generated list): the API version from the first
 * line, "What admins have to do" unless it is the usual sentence, and the bullet lines under "New", "Fixed" and
 * "Other changes" without "by @someone in <link>". Only plain text comes out; nothing of it is HTML.
 */
data class ReleaseNotes(
    val apiVersion: String?,
    val adminNotes: String?,
    val sections: List<Section>,
) {
    enum class Kind { NEW, FIXED, OTHER }

    data class Section(
        val kind: Kind,
        val items: List<String>,
    )

    companion object {
        private const val USUAL = "Nothing beyond the usual update."
        private val API_VERSION = Regex("""\bAPI (\d+\.\d+\.\d+)\b""")
        private val AUTHOR = Regex("""\s+by @[\w-]+(?:\[bot])?\s+in\s+\S+\s*$""")
        private val HEADINGS =
            mapOf("### New" to Kind.NEW, "### Fixed" to Kind.FIXED, "### Other changes" to Kind.OTHER)

        fun parse(text: String): ReleaseNotes {
            val lines = text.replace("\r\n", "\n").lines()
            val api = lines.firstOrNull()?.let { API_VERSION.find(it)?.groupValues?.get(1) }
            return ReleaseNotes(api, adminNotes(lines), sections(lines))
        }

        private fun adminNotes(lines: List<String>): String? {
            val start = lines.indexOfFirst { it.trim() == "## What admins have to do" }
            if (start < 0) return null
            val text =
                lines
                    .drop(start + 1)
                    .takeWhile { !it.startsWith("**Update by hand") && !it.startsWith("## ") && !it.startsWith("<!--") }
                    .joinToString("\n")
                    .trim()
            return text.takeIf { it.isNotEmpty() && it != USUAL }
        }

        private fun sections(lines: List<String>): List<Section> {
            val items = mutableMapOf<Kind, MutableList<String>>()
            var kind: Kind? = null
            lines.forEach { line ->
                when {
                    line.trim() in HEADINGS -> {
                        kind = HEADINGS.getValue(line.trim())
                    }

                    line.startsWith("#") -> {
                        kind = null
                    }

                    kind != null && (line.startsWith("* ") || line.startsWith("- ")) -> {
                        items.getOrPut(checkNotNull(kind)) { mutableListOf() } +=
                            line.substring(2).replace(AUTHOR, "").trim()
                    }
                }
            }
            return Kind.entries.mapNotNull { k -> items[k]?.let { Section(k, it) } }
        }
    }
}
