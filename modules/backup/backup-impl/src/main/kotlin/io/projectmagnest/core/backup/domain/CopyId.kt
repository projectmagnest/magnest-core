package io.projectmagnest.core.backup.domain

import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

/**
 * The name of a copy before an update: its time in UTC and the version that made it, such as
 * `20261225T120000Z_0.1.0-alpha.2`. It is also its folder name, so it holds only safe characters; ids sort by time.
 */
@JvmInline
value class CopyId(
    val value: String,
) {
    init {
        require(FORMAT.matches(value)) { "Not a copy id: '$value'" }
    }

    override fun toString(): String = value

    companion object {
        /** The updater checks the same format (updater/docs). */
        val FORMAT = Regex("""^\d{8}T\d{6}Z_(dev|\d+\.\d+\.\d+(-alpha\.[1-9]\d*)?)$""")
        private val TIME: DateTimeFormatter =
            DateTimeFormatter
                .ofPattern(
                    "yyyyMMdd'T'HHmmss'Z'",
                ).withZone(ZoneOffset.UTC)

        fun of(
            createdAt: Instant,
            version: String,
        ): CopyId = CopyId("${TIME.format(createdAt.truncatedTo(ChronoUnit.SECONDS))}_$version")

        fun parseOrNull(value: String): CopyId? = if (FORMAT.matches(value)) CopyId(value) else null
    }
}
