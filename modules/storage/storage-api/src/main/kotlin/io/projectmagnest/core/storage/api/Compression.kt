package io.projectmagnest.core.storage.api

/**
 * How a user's compressed images are made (CORE-IMG-14): the longest side in pixels (the short side for very tall or
 * wide images) and the WebP quality in percent. The users context decides which values are offered.
 */
data class CompressionSettings(
    val maxSide: Int,
    val quality: Int,
)

/**
 * How a stored image was compressed (CORE-COMP-1): the settings used and the original before it, as it was shown
 * (camera rotation applied).
 */
data class CompressionDetails(
    val maxSide: Int,
    val quality: Int,
    val originalWidth: Int,
    val originalHeight: Int,
    val originalSize: Long,
)

/** What compressing a stored image did (CORE-COMP-3). */
sealed interface CompressionOutcome {
    /** A new file, or an identical one already stored; the old file is untouched until it is released. */
    data class Compressed(
        val image: StoredImage,
    ) : CompressionOutcome

    /** The result would not be smaller: nothing was stored. */
    data object NotSmaller : CompressionOutcome

    /** Animated images are never compressed. */
    data object Animated : CompressionOutcome
}
