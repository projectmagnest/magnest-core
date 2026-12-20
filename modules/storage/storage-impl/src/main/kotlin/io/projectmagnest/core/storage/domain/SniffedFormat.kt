package io.projectmagnest.core.storage.domain

import io.projectmagnest.core.storage.api.ImageFormat

/** What the first bytes of a file say it is (CORE-IMG-4: the content decides, never the name). */
sealed interface SniffedFormat {
    /** One of the formats Magnest saves. [animatedSequence]: an AVIF image sequence (brand `avis`). */
    data class Supported(
        val format: ImageFormat,
        val animatedSequence: Boolean = false,
    ) : SniffedFormat

    /** HEIC or HEIF: refused for now, the user should save it as JPEG. */
    data object Heic : SniffedFormat

    /** Anything else, SVG included. */
    data object Unsupported : SniffedFormat
}
