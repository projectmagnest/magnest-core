package io.projectmagnest.core.backup.api

import io.projectmagnest.core.common.error.ServerFaultException

/**
 * The copy before an update could not be made (CORE-UPD-8): the update must not start. Nothing was changed; a
 * half-written copy is removed. [code] tells the admin why: [NOT_ENOUGH_SPACE] (with [requiredBytes] and
 * [freeBytes]) or [FAILED].
 */
class UpdateCopyFailedException(
    code: String,
    message: String,
    val requiredBytes: Long? = null,
    val freeBytes: Long? = null,
    cause: Throwable? = null,
) : ServerFaultException(code, message, cause) {
    companion object {
        const val NOT_ENOUGH_SPACE = "backup.not-enough-space"
        const val FAILED = "backup.copy-failed"
    }
}
