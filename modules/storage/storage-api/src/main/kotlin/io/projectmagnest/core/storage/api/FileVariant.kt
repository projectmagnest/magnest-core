package io.projectmagnest.core.storage.api

/** The stored file itself, or one of its previews (CORE-IMG-8, 9). */
enum class FileVariant {
    /** The file as it is stored. */
    STORED,

    /** WebP, 400 px wide (not enlarged), the first frame of an animated image. */
    SMALL,

    /** WebP, 1200 px wide (not enlarged), the first frame of an animated image. */
    MEDIUM,

    /** Animated WebP, 400 px wide; exists only for animated images that libvips can read as animation. */
    ANIMATED,
}
