package io.projectmagnest.core.storage.domain

import io.projectmagnest.core.storage.api.CompressionSettings
import io.projectmagnest.core.storage.api.SaveMode
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** The rules for "Compressed" (CORE-IMG-3, 14; CORE-COMP-3). */
object Compression {
    /** WebP cannot store an image with a side longer than this. */
    const val MAX_WEBP_SIDE = 16_383

    /** A long side more than this many times the short side makes a very tall or wide image (full-page screenshots). */
    const val TALL_RATIO = 3

    /**
     * About how many bytes one pixel takes at each quality, measured on photos (see storage docs, "Compression"):
     * the estimate for the confirmations, never a promise.
     */
    private val BYTES_PER_PIXEL = mapOf(90 to 0.29, 95 to 0.40, 100 to 0.54)
    private const val FALLBACK_BYTES_PER_PIXEL = 0.40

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

    /**
     * The size in pixels of the compressed image: the longest side at most [CompressionSettings.maxSide]; for a very
     * tall or wide image (long side more than [TALL_RATIO] times the short side) the short side instead, so that it
     * stays readable. Never enlarged, and no side longer than WebP allows.
     */
    fun targetSize(
        width: Int,
        height: Int,
        settings: CompressionSettings,
    ): Pair<Int, Int> {
        val long = max(width, height)
        val short = min(width, height)
        val measured = if (long > TALL_RATIO.toLong() * short) short else long
        val scale = minOf(1.0, settings.maxSide.toDouble() / measured, MAX_WEBP_SIDE.toDouble() / long)
        return scaled(width, scale) to scaled(height, scale)
    }

    /** About how many bytes the compressed version of a [width] × [height] image takes. */
    fun estimateSize(
        width: Int,
        height: Int,
        settings: CompressionSettings,
    ): Long {
        val (w, h) = targetSize(width, height, settings)
        return (w.toLong() * h * (BYTES_PER_PIXEL[settings.quality] ?: FALLBACK_BYTES_PER_PIXEL)).toLong()
    }

    private fun scaled(
        side: Int,
        scale: Double,
    ) = (side * scale).roundToInt().coerceAtLeast(1)
}
