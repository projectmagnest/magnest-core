package io.projectmagnest.core.storage.api

/** Image formats Magnest saves (CORE-IMG-4). HEIC and SVG are refused, see [ImageRejection]. */
enum class ImageFormat(
    val mimeType: String,
) {
    JPEG("image/jpeg"),
    PNG("image/png"),
    GIF("image/gif"),
    WEBP("image/webp"),
    AVIF("image/avif"),
}
