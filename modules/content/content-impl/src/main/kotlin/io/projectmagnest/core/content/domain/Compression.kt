package io.projectmagnest.core.content.domain

import io.projectmagnest.core.common.error.ConflictException
import io.projectmagnest.core.common.error.NotFoundException

/**
 * How a compressed image was made (CORE-COMP-1): the settings used and the file before compressing, as it was shown.
 * The sizes from before are unknown for images compressed before they were recorded (fixed 2560 px / 90 % then).
 */
data class CompressionInfo(
    val maxSide: Int,
    val quality: Int,
    val originalWidth: Int? = null,
    val originalHeight: Int? = null,
    val originalSize: Long? = null,
) {
    companion object {
        /** What images compressed before the settings existed were made with. */
        val BEFORE_SETTINGS = CompressionInfo(maxSide = 2560, quality = 90)
    }
}

/** A user's settings for saving images (CORE-IMG-3, 14, 16), as content needs them. */
data class SaveSettings(
    val lastChoiceCompressed: Boolean,
    val maxSide: Int,
    val quality: Int,
    val alwaysCompress: Boolean,
) {
    companion object {
        /** For an account the users context does not know as active (it is refused elsewhere). */
        val DEFAULT = SaveSettings(lastChoiceCompressed = true, maxSide = 1024, quality = 95, alwaysCompress = false)
    }
}

/** The rules for offering and suggesting "Compress" (CORE-COMP-2, 3). */
object CompressionRules {
    /** Originals above this size (1 MB, as the web app counts) get the quiet suggestion. */
    const val SUGGEST_ABOVE_BYTES = 1_000_000L

    /** "Compress" is offered for every original that is not animated, also after "Keep original". */
    fun canCompress(file: ImageFile): Boolean = file.compression == null && !file.animated

    fun suggest(
        file: ImageFile,
        keepOriginal: Boolean,
    ): Boolean = canCompress(file) && !keepOriginal && file.size > SUGGEST_ABOVE_BYTES

    /** About how much compressing frees: nothing while another image uses the file, never more than the file. */
    fun freedEstimate(
        originalSize: Long,
        estimatedCompressedSize: Long,
        shared: Boolean,
    ): Long = if (shared) 0 else (originalSize - estimatedCompressedSize).coerceIn(0, originalSize)
}

class ImageAnimatedException : ConflictException("content.image-animated", "Animated images are never compressed.")

class ImageAlreadyCompressedException :
    ConflictException("content.image-already-compressed", "This image is compressed already.")

class CompressionNotSmallerException :
    ConflictException("content.compression-not-smaller", "Compressing would not make this image smaller.")

class CompressionRunNotFoundException :
    NotFoundException("content.compression-run-not-found", "No such compression run.")

/** What happened to one image of a run (CORE-COMP-4). */
enum class RunItemState {
    PENDING,
    COMPRESSED,

    /** Already compressed, animated, would not get smaller, or moved to the trash meanwhile. */
    SKIPPED,

    /** The file could not be read; the image stays unchanged. */
    FAILED,
    ;

    val stored: String get() = name.lowercase()

    companion object {
        fun ofStored(value: String): RunItemState = entries.first { it.stored == value }
    }
}

/** A run of compressing several images in the background, with its summary so far (CORE-COMP-4). */
data class CompressionRun(
    val id: java.util.UUID,
    val startedAt: java.time.Instant,
    val finishedAt: java.time.Instant?,
    val total: Int,
    val compressed: Int,
    val skipped: Int,
    val failed: Int,
    val freedBytes: Long,
)
