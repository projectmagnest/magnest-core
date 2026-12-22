package io.projectmagnest.core.storage.api

/** How an image is saved (CORE-IMG-3). */
enum class SaveMode {
    /** The file exactly as it is. */
    ORIGINAL,

    /**
     * WebP with the user's [CompressionSettings], metadata kept. Animated images, and images that would not get
     * smaller, are kept as they are.
     */
    COMPRESSED,
}
