package io.projectmagnest.core.updates.domain

// What the ports report when something outside Magnest refuses or fails.

/** The copy could not be made; [code] is the backup context's error code, such as `backup.not-enough-space`. */
class CopyFailedException(
    val code: String,
    message: String,
    cause: Throwable? = null,
) : RuntimeException(message, cause)

class ReleaseSourceUnavailableException(
    message: String,
    cause: Throwable? = null,
) : RuntimeException(message, cause)

class UpdaterRefusedException(
    val code: String,
    message: String,
    cause: Throwable? = null,
) : RuntimeException(message, cause)

class UpdaterUnreachableException(
    message: String,
    cause: Throwable? = null,
) : RuntimeException(message, cause)
