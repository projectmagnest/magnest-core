package io.projectmagnest.core.storage.api

import io.projectmagnest.core.common.error.ConflictException
import io.projectmagnest.core.common.error.RuleViolationException

/** Why an uploaded file is not saved (CORE-IMG-4, 5). Each reason has a stable error code. */
enum class ImageRejection(
    val code: String,
) {
    /** Not one of the [ImageFormat]s, SVG included (it can contain scripts). */
    UNSUPPORTED("storage.image-unsupported"),

    /** HEIC/HEIF: refused for now (patents); the user should save the photo as JPEG first. */
    HEIC("storage.image-heic"),

    /** Larger than the file size limit, measured before compression. */
    TOO_LARGE("storage.image-too-large"),

    /** More pixels than allowed; checked from the header, before the image is unpacked. */
    TOO_MANY_PIXELS("storage.image-too-many-pixels"),

    /** Looks like a supported image, but cannot be read. */
    UNREADABLE("storage.image-unreadable"),
}

/** An uploaded file is not saved, with the [reason]. HTTP 422. */
class ImageRejectedException(
    val reason: ImageRejection,
) : RuleViolationException(reason.code, "The image was not saved: ${reason.name.lowercase()}")

/** Too little free disk space to save anything (CORE-IMG-12). Browsing and deleting still work. HTTP 409. */
class DiskFullException :
    ConflictException("storage.disk-full", "There is not enough free disk space to save images")
