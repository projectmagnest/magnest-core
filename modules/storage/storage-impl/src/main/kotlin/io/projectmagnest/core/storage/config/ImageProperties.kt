package io.projectmagnest.core.storage.config

import org.springframework.boot.context.properties.ConfigurationProperties
import org.springframework.util.unit.DataSize

/**
 * Settings for saving images (CORE-IMG-4), in the settings file as MAGNEST_IMAGES_*.
 *
 * @property maxFileSize the largest image file, measured before compression (`MAGNEST_IMAGES_MAX_FILE_SIZE`)
 * @property maxPixels the most pixels of one image, checked before it is unpacked (`MAGNEST_IMAGES_MAX_PIXELS`)
 * @property processingThreads how many images are processed at the same time; libvips itself uses several threads
 *   for each (`MAGNEST_IMAGES_PROCESSING_THREADS`, default half of the processors, at least 1)
 */
@ConfigurationProperties(prefix = "magnest.images")
data class ImageProperties(
    val maxFileSize: DataSize = DataSize.ofMegabytes(DEFAULT_MAX_FILE_SIZE_MB),
    val maxPixels: Long = DEFAULT_MAX_PIXELS,
    val processingThreads: Int = (Runtime.getRuntime().availableProcessors() / 2).coerceAtLeast(1),
) {
    init {
        require(processingThreads > 0) { "magnest.images.processing-threads must be at least 1" }
    }

    private companion object {
        const val DEFAULT_MAX_FILE_SIZE_MB = 35L
        const val DEFAULT_MAX_PIXELS = 100_000_000L
    }
}
