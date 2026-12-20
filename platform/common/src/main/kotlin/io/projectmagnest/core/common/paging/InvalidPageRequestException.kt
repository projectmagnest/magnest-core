package io.projectmagnest.core.common.paging

import io.projectmagnest.core.common.error.BadRequestException

/**
 * A wrong `limit` or `after` parameter (HTTP 400). On `paging.cursor-invalid` clients load the list from the start:
 * the cursor is malformed, from another list, filter or sort, or from an older format.
 */
class InvalidPageRequestException private constructor(
    code: String,
    message: String,
) : BadRequestException(code, message) {
    companion object {
        const val LIMIT_INVALID = "paging.limit-invalid"
        const val CURSOR_INVALID = "paging.cursor-invalid"

        fun limit() = InvalidPageRequestException(LIMIT_INVALID, "limit must be 1 to ${PageRequest.MAX_LIMIT}")

        fun cursor() = InvalidPageRequestException(CURSOR_INVALID, "The cursor does not belong to this list")
    }
}
