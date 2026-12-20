package io.projectmagnest.core.storage.domain

import io.projectmagnest.core.storage.api.ImageRejectedException
import io.projectmagnest.core.storage.api.ImageRejection

/**
 * The limits for one uploaded image (CORE-IMG-4), set by the admin in the settings file.
 *
 * @property maxFileSize bytes, measured before compression (default 35 MB)
 * @property maxPixels pixels of one frame, checked from the header before the image is unpacked (default 100 MP)
 */
data class ImageLimits(
    val maxFileSize: Long,
    val maxPixels: Long,
) {
    init {
        require(maxFileSize > 0) { "The largest image file must be larger than 0 bytes" }
        require(maxPixels > 0) { "The largest image must have more than 0 pixels" }
    }

    fun checkPixels(
        width: Int,
        height: Int,
    ) {
        if (width.toLong() * height.toLong() > maxPixels) throw ImageRejectedException(ImageRejection.TOO_MANY_PIXELS)
    }
}
