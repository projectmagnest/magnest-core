package io.projectmagnest.core.persistence

import io.projectmagnest.core.common.paging.CursorCodec
import io.projectmagnest.core.common.paging.Page
import io.projectmagnest.core.common.paging.PageRequest
import org.jooq.Condition
import org.jooq.Field
import org.jooq.Record
import org.jooq.Select
import org.jooq.SelectConditionStep
import org.jooq.SortField
import org.jooq.impl.DSL

/**
 * A long list read in parts with keyset paging (platform/persistence/docs/paging.md): sorted by [keys], each part
 * continuing after the last item of the previous one. Declare one per list in the persistence adapter:
 *
 * ```
 * private val listing = KeysetListing("admin-users",
 *     SortKey.string("display-name", lower(APP_USER.DISPLAY_NAME)), SortKey.uuid("id", APP_USER.ID))
 *
 * listing.fetch(request, mapOf("q" to q)) { keyColumns ->
 *     dsl.select(APP_USER.ID, APP_USER.USERNAME, *keyColumns.toTypedArray()).from(APP_USER).where(condition)
 * }.map { record -> … }
 * ```
 *
 * Rules: the last key is unique (the id), so the order is total; no key is ever `NULL`; an index covers the keys in
 * this order and direction; [filters] holds every filter value of the query, so a cursor cannot be reused with other
 * filters.
 */
class KeysetListing(
    val name: String,
    val keys: List<SortKey<*>>,
) {
    constructor(name: String, vararg keys: SortKey<*>) : this(name, keys.toList())

    init {
        require(keys.isNotEmpty()) { "A listing needs at least one sort key" }
        require(keys.map { it.name }.toSet().size == keys.size) { "Sort key names must differ" }
    }

    /** The key expressions under their own aliases: the query must select them, the cursor is read from them. */
    val keyColumns: List<Field<*>> = keys.mapIndexed { index, key -> key.field.`as`("$KEY_ALIAS$index") }

    /** The order of the list, for queries that read it without paging. */
    val orderBy: List<SortField<*>> = keys.map { it.sortField() }

    /**
     * One part of the list: [query] builds the filtered select (with [keyColumns] selected); this adds the position,
     * the order and the limit, and reads `limit + 1` rows to know whether more follow, without counting.
     */
    fun <R : Record> fetch(
        request: PageRequest,
        filters: Map<String, String?> = emptyMap(),
        query: (keyColumns: List<Field<*>>) -> SelectConditionStep<R>,
    ): Page<R> {
        val rows = select(request, filters, query).fetch()
        // A NULL key would be skipped silently on the next page: refuse it on any row, not only the last one.
        rows.forEach { row -> keys.forEachIndexed { index, key -> key.text(row.get("$KEY_ALIAS$index")) } }
        val more = rows.size > request.limit
        val items = rows.take(request.limit)
        val next = if (more) cursorAfter(items.last(), filters) else null
        return Page(items, next)
    }

    /** The statement [fetch] runs; for tests that look at the query plan. */
    fun <R : Record> select(
        request: PageRequest,
        filters: Map<String, String?> = emptyMap(),
        query: (keyColumns: List<Field<*>>) -> SelectConditionStep<R>,
    ): Select<R> {
        val position = request.after?.let { after(CursorCodec.decode(it, fingerprint(filters), keys.size)) }
        return query(keyColumns)
            .and(position ?: DSL.noCondition())
            .orderBy(orderBy)
            .limit(request.limit + 1)
    }

    private fun cursorAfter(
        last: Record,
        filters: Map<String, String?>,
    ) = CursorCodec.encode(
        fingerprint(filters),
        keys.mapIndexed { index, key -> key.text(last.get("$KEY_ALIAS$index")) },
    )

    /**
     * Rows strictly after the position. Keys all in one direction: one row comparison `(k1, k2) > (v1, v2)`, which
     * PostgreSQL answers from the index. Mixed directions: `k1 ≥ v1 AND (k1 > v1 OR (k1 = v1 AND k2 < v2) …)`; the
     * first part lets the index narrow the range.
     */
    private fun after(values: List<String>): Condition {
        val sameDirection = keys.all { it.descending == keys.first().descending }
        if (sameDirection) {
            val columns = DSL.row(keys.map { it.field })
            val bound = DSL.row(keys.mapIndexed { index, key -> key.bound(values[index]) })
            return if (keys.first().descending) columns.lt(bound) else columns.gt(bound)
        }
        val branches =
            keys.indices.map { index ->
                DSL.and(
                    keys.take(index).mapIndexed { before, key -> key.equalTo(values[before]) } +
                        keys[index].after(values[index]),
                )
            }
        return keys.first().atOrAfter(values.first()).and(DSL.or(branches))
    }

    private fun fingerprint(filters: Map<String, String?>): String =
        CursorCodec.fingerprint(
            listOf(LISTING_FORMAT, name) +
                keys.map { it.description } +
                filters.toSortedMap().map { (key, value) -> if (value == null) "$key∅" else "$key=$value" },
        )

    private companion object {
        const val KEY_ALIAS = "keyset_"

        /** Changing how listings sort or filter in general? Change this, and every old cursor is refused. */
        const val LISTING_FORMAT = "keyset-1"
    }
}
