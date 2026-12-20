package io.projectmagnest.core.storage.domain

import io.projectmagnest.core.storage.api.FileVariant
import io.projectmagnest.core.storage.api.ImageFormat

/** Previews of every stored image (CORE-IMG-8, 9; PRD backend "Image files"): WebP, proportions kept, not enlarged. */
object Previews {
    const val SMALL_WIDTH = 400
    const val MEDIUM_WIDTH = 1200

    /**
     * Which previews an image gets. An animated preview is made only where libvips reads the animation (GIF, WebP);
     * animated PNG and AVIF sequences keep their still previews.
     */
    fun variantsFor(
        format: ImageFormat,
        animated: Boolean,
    ): List<FileVariant> =
        if (animated && format in ANIMATION_READABLE) {
            listOf(FileVariant.SMALL, FileVariant.MEDIUM, FileVariant.ANIMATED)
        } else {
            listOf(FileVariant.SMALL, FileVariant.MEDIUM)
        }

    fun widthOf(variant: FileVariant): Int =
        when (variant) {
            FileVariant.MEDIUM -> MEDIUM_WIDTH
            FileVariant.SMALL, FileVariant.ANIMATED -> SMALL_WIDTH
            FileVariant.STORED -> error("The stored file is not a preview")
        }

    private val ANIMATION_READABLE = setOf(ImageFormat.GIF, ImageFormat.WEBP)
}
