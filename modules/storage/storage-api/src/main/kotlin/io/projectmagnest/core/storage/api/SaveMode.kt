package io.projectmagnest.core.storage.api

/** How an image is saved (CORE-IMG-3). */
enum class SaveMode {
    /** The file exactly as it is. */
    ORIGINAL,

    /**
     * High-quality WebP, longest side at most 2560 px, metadata kept. Animated images, and images that would get
     * larger, are kept as they are.
     */
    COMPRESSED,
}
