package io.projectmagnest.core.persistence

import io.projectmagnest.core.common.paging.InvalidPageRequestException
import org.jooq.Condition
import org.jooq.Field
import org.jooq.Nullability
import org.jooq.SortField
import org.jooq.TableField
import org.jooq.impl.DSL
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit
import java.util.UUID

/**
 * One sort key of a [KeysetListing]: a column or expression, its direction, and how its value is written into a
 * cursor. [name] is part of the listing's fingerprint: renaming it makes old cursors invalid, which is safe.
 *
 * The expression must never be `NULL`: SQL comparisons with `NULL` are never true, so rows would be skipped. A
 * nullable generated column is refused here, unless `nullsExcludedByFilter` says that every query of the listing
 * filters `NULL` out (e.g. `deleted_at` in a list of deleted accounts); a `NULL` read while paging fails loudly.
 */
class SortKey<T : Any> private constructor(
    val name: String,
    internal val field: Field<T?>,
    val descending: Boolean,
    private val type: KeyType<T>,
    private val nullsExcludedByFilter: Boolean,
) {
    init {
        // Generated columns know whether they are NOT NULL; expressions are checked on every row read instead.
        val nullable =
            field.dataType.nullability() == Nullability.NULL ||
                (field is TableField<*, *> && field.dataType.nullable())
        require(!nullable || nullsExcludedByFilter) {
            "Sort key '$name' can be NULL: use coalesce, or nullsExcludedByFilter when every query filters NULL out"
        }
    }

    /** The same key, newest or largest first. */
    fun desc(): SortKey<T> = SortKey(name, field, true, type, nullsExcludedByFilter)

    internal val description: String get() = "$name ${if (descending) "DESC" else "ASC"} ${type.name}"

    internal fun sortField(): SortField<T?> = if (descending) field.desc() else field.asc()

    internal fun text(value: Any?): String {
        checkNotNull(value) { "Sort key '$name' is NULL: sort keys must never be NULL (use coalesce)" }
        return type.toText(type.cast(value))
    }

    internal fun bound(text: String): Field<T?> = DSL.`val`(type.fromText(text), field)

    /** This key is strictly after [text] in list order. */
    internal fun after(text: String): Condition = if (descending) field.lt(bound(text)) else field.gt(bound(text))

    /** This key is at [text] or after it in list order. */
    internal fun atOrAfter(text: String): Condition = if (descending) field.le(bound(text)) else field.ge(bound(text))

    internal fun equalTo(text: String): Condition = field.eq(bound(text))

    companion object {
        fun string(
            name: String,
            field: Field<String?>,
            nullsExcludedByFilter: Boolean = false,
        ): SortKey<String> = SortKey(name, field, false, KeyType.Text, nullsExcludedByFilter)

        /** A `timestamptz` column; written into cursors in microseconds, the precision of PostgreSQL. */
        fun timestamp(
            name: String,
            field: Field<OffsetDateTime?>,
            nullsExcludedByFilter: Boolean = false,
        ): SortKey<OffsetDateTime> = SortKey(name, field, false, KeyType.Timestamp, nullsExcludedByFilter)

        fun uuid(
            name: String,
            field: Field<UUID?>,
            nullsExcludedByFilter: Boolean = false,
        ): SortKey<UUID> = SortKey(name, field, false, KeyType.Uuid, nullsExcludedByFilter)

        fun long(
            name: String,
            field: Field<Long?>,
            nullsExcludedByFilter: Boolean = false,
        ): SortKey<Long> = SortKey(name, field, false, KeyType.Number, nullsExcludedByFilter)
    }
}

/** How a key's value is written into a cursor and read back; reading refuses anything not written this way. */
internal sealed class KeyType<T : Any>(
    val name: String,
    private val javaType: Class<T>,
) {
    fun cast(value: Any): T = javaType.cast(value)

    abstract fun toText(value: T): String

    abstract fun parse(text: String): T?

    fun fromText(text: String): T =
        try {
            parse(text)?.takeIf { toText(it) == text }
        } catch (_: IllegalArgumentException) {
            null
        } catch (_: ArithmeticException) {
            null
        } ?: throw InvalidPageRequestException.cursor()

    data object Text : KeyType<String>("text", String::class.java) {
        override fun toText(value: String): String = value

        override fun parse(text: String): String = text
    }

    data object Timestamp : KeyType<OffsetDateTime>("timestamp", OffsetDateTime::class.java) {
        override fun toText(value: OffsetDateTime): String =
            ChronoUnit.MICROS.between(Instant.EPOCH, value.toInstant()).toString()

        override fun parse(text: String): OffsetDateTime? =
            text.toLongOrNull()?.let { Instant.EPOCH.plus(it, ChronoUnit.MICROS).atOffset(ZoneOffset.UTC) }
    }

    data object Uuid : KeyType<UUID>("uuid", UUID::class.java) {
        override fun toText(value: UUID): String = value.toString()

        override fun parse(text: String): UUID = UUID.fromString(text)
    }

    data object Number : KeyType<Long>("long", Long::class.javaObjectType) {
        override fun toText(value: Long): String = value.toString()

        override fun parse(text: String): Long? = text.toLongOrNull()
    }
}
