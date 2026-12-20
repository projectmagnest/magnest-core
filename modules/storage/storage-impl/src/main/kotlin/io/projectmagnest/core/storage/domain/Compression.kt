package io.projectmagnest.core.storage.domain

import io.projectmagnest.core.storage.api.SaveMode

/** The rules for "Compressed" (CORE-IMG-3). */
object Compression {
    /** The longest side of a compressed image. Smaller images are not enlarged. */
    const val MAX_SIDE = 2560

    /** WebP quality of compressed images: high, so that the difference is hard to see. */
    const val QUALITY = 90

    /** Animated images are never compressed, so that the animation keeps working. */
    fun shouldTry(
        mode: SaveMode,
        animated: Boolean,
    ): Boolean = mode == SaveMode.COMPRESSED && !animated

    /** If compressing would make a file larger (or not smaller), the original is kept. */
    fun keepCompressed(
        compressedSize: Long,
        originalSize: Long,
    ): Boolean = compressedSize < originalSize
}
