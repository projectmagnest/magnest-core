package io.projectmagnest.core.storage.domain

/** The upload is larger than allowed (CORE-IMG-4). */
class UploadTooLargeException : RuntimeException("The upload is larger than allowed")

/** The file looks like an image but cannot be read (CORE-IMG-5). */
class UnreadableImageException(
    message: String,
    cause: Throwable? = null,
) : RuntimeException(message, cause)
