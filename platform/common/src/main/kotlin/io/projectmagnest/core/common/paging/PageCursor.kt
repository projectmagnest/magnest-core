package io.projectmagnest.core.common.paging

/**
 * An opaque position in a list: clients send back exactly what they received as `nextCursor`. Only the listing that
 * made it reads it (`CursorCodec`). It holds sort values of an item the caller already received, never anything
 * else: every filter and permission is applied again on each request.
 */
@JvmInline
value class PageCursor private constructor(
    val value: String,
) {
    override fun toString(): String = "PageCursor"

    companion object {
        /** Longest cursor accepted; longer ones are refused without decoding. */
        const val MAX_LENGTH = 1024

        /** A cursor made by [CursorCodec]. */
        internal fun of(value: String): PageCursor = PageCursor(value)

        /** The cursor if [value] can be one (prefix, length, characters); `null` otherwise. */
        fun parse(value: String): PageCursor? = value.takeIf { CursorCodec.looksLikeCursor(it) }?.let(::PageCursor)
    }
}
