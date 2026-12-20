package io.projectmagnest.core.storage.api

/**
 * The limits for one uploaded image as the admin set them (CORE-IMG-4), for clients that check before uploading.
 *
 * @property maxFileSize bytes, measured before compression
 * @property maxPixels pixels of one frame
 */
data class UploadLimits(
    val maxFileSize: Long,
    val maxPixels: Long,
)
