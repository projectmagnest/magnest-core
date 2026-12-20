package io.projectmagnest.core.common.paging

/** A part of a list: [items] in list order and the position after the last one, `null` when the list ends here. */
data class Page<T>(
    val items: List<T>,
    val next: PageCursor?,
) {
    fun <R> map(transform: (T) -> R): Page<R> = Page(items.map(transform), next)

    companion object {
        fun <T> empty(): Page<T> = Page(emptyList(), null)
    }
}
