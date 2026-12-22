package io.projectmagnest.core.users.api

/**
 * How a user's images are saved (CORE-IMG-3, 14, 16), for the context that saves them.
 *
 * @property lastChoiceCompressed the web app's save popup was last left on "Compressed"
 * @property maxSide longest side of compressed images in pixels (1024, 1080 or 1280)
 * @property quality WebP quality of compressed images in percent (90, 95 or 100)
 * @property alwaysCompress an admin turned originals off for everyone
 */
data class ImageSaveSettings(
    val lastChoiceCompressed: Boolean,
    val maxSide: Int,
    val quality: Int,
    val alwaysCompress: Boolean,
)
