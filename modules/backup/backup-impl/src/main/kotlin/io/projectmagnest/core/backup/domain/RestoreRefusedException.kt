package io.projectmagnest.core.backup.domain

/**
 * A restore was requested but cannot be carried out, so the server does not start: starting without it would run
 * this version on a database that a newer one may have changed. The log says what to do
 * (`config/RestoreFailureAnalyzer`).
 */
class RestoreRefusedException(
    val reason: Reason,
    val copyId: String,
    message: String,
    cause: Throwable? = null,
) : RuntimeException(message, cause) {
    enum class Reason {
        /** The copy is missing or was not finished. */
        COPY_MISSING,

        /** The copy was made by another version than this one. */
        OTHER_VERSION,

        /** A file of the copy does not have its recorded size or checksum. */
        COPY_DAMAGED,

        /** Putting back the database or the data folder failed. */
        RESTORE_FAILED,
    }
}
