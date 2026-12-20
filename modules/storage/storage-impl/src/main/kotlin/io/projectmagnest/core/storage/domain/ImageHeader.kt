package io.projectmagnest.core.storage.domain

/**
 * What an image says about itself without being unpacked.
 *
 * @property width width of one frame as stored
 * @property height height of one frame as stored
 * @property orientation EXIF orientation 1–8 (1 = as stored)
 * @property frames number of frames; more than one means animated
 */
data class ImageHeader(
    val width: Int,
    val height: Int,
    val orientation: Int = 1,
    val frames: Int = 1,
) {
    /** Orientations 5–8 turn the image by 90°: it is shown with width and height swapped. */
    val shownWidth: Int get() = if (orientation in TURNED) height else width
    val shownHeight: Int get() = if (orientation in TURNED) width else height

    private companion object {
        val TURNED = 5..8
    }
}
