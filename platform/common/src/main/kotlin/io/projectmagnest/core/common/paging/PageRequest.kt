package io.projectmagnest.core.common.paging

/**
 * One part of a long list (keyset paging, PRD architecture/backend.md "Loading long lists"): at most [limit] items
 * after the position [after], or from the start when [after] is `null`. See platform/persistence/docs/paging.md.
 */
class PageRequest private constructor(
    val limit: Int,
    val after: PageCursor?,
) {
    override fun toString(): String = "PageRequest(limit=$limit, after=${after != null})"

    companion object {
        const val DEFAULT_LIMIT = 50
        const val MAX_LIMIT = 100

        /** The first part of a list. */
        fun first(limit: Int = DEFAULT_LIMIT): PageRequest = of(limit, null)

        /**
         * Builds a request from the HTTP parameters `limit` and `after`. Throws [InvalidPageRequestException] with
         * `paging.limit-invalid` (not 1 to [MAX_LIMIT]) or `paging.cursor-invalid` (not a cursor at all). Whether
         * the cursor belongs to the listing is checked when the listing reads it.
         */
        fun of(
            limit: Int?,
            after: String?,
        ): PageRequest {
            val checkedLimit = limit ?: DEFAULT_LIMIT
            if (checkedLimit !in 1..MAX_LIMIT) throw InvalidPageRequestException.limit()
            val cursor = after?.let { PageCursor.parse(it) ?: throw InvalidPageRequestException.cursor() }
            return PageRequest(checkedLimit, cursor)
        }
    }
}
