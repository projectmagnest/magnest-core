package io.projectmagnest.core.persistence

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.assertions.withClue
import io.kotest.matchers.collections.shouldContainAll
import io.kotest.matchers.collections.shouldNotBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import io.projectmagnest.core.common.paging.InvalidPageRequestException
import io.projectmagnest.core.common.paging.PageCursor
import io.projectmagnest.core.common.paging.PageRequest
import org.jooq.Condition
import org.jooq.DSLContext
import org.jooq.Field
import org.jooq.Record
import org.jooq.SQLDialect
import org.jooq.impl.DSL
import org.jooq.impl.DSL.lower
import org.jooq.impl.SQLDataType
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.testcontainers.postgresql.PostgreSQLContainer
import java.sql.DriverManager
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.Base64
import java.util.UUID
import kotlin.random.Random

/**
 * Proves the paging guarantees of platform/persistence/docs/paging.md against PostgreSQL: pages add up to exactly
 * the unpaged list, also with many equal sort values, mixed directions and changes between pages.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class KeysetListingTest {
    private val postgres =
        PostgreSQLContainer(System.getProperty("magnest.postgres-image", "postgres:18-alpine")).apply { start() }
    private val connection = DriverManager.getConnection(postgres.jdbcUrl, postgres.username, postgres.password)
    private val dsl: DSLContext = DSL.using(connection, SQLDialect.POSTGRES)
    private val random = Random(20261220)

    private val item = DSL.table(DSL.name("item"))
    private val id: Field<UUID?> = DSL.field(DSL.name("item", "id"), SQLDataType.UUID.nullable(false))
    private val name: Field<String?> = DSL.field(DSL.name("item", "name"), SQLDataType.CLOB.nullable(false))
    private val category: Field<String?> = DSL.field(DSL.name("item", "category"), SQLDataType.CLOB.nullable(false))
    private val rank: Field<Long?> = DSL.field(DSL.name("item", "rank"), SQLDataType.BIGINT.nullable(false))

    // Declared like jOOQ's generated columns: NOT NULL columns say so.
    private val createdAt: Field<OffsetDateTime?> =
        DSL.field(DSL.name("item", "created_at"), SQLDataType.TIMESTAMPWITHTIMEZONE.nullable(false))
    private val note: Field<String?> = DSL.field(DSL.name("item", "note"), SQLDataType.CLOB)

    private val byName = KeysetListing("by-name", SortKey.string("name", lower(name)), SortKey.uuid("id", id))
    private val newestFirst =
        KeysetListing("newest", SortKey.timestamp("created", createdAt).desc(), SortKey.uuid("id", id).desc())
    private val mixed =
        KeysetListing(
            "mixed",
            SortKey.long("rank", rank),
            SortKey.timestamp("created", createdAt).desc(),
            SortKey.uuid("id", id),
        )
    private val categoryThenRank =
        KeysetListing(
            "category-rank",
            SortKey.string("category", category),
            SortKey.long("rank", rank).desc(),
            SortKey.uuid("id", id),
        )
    private val listings = listOf(byName, newestFirst, mixed, categoryThenRank)

    @BeforeEach
    fun createTable() {
        dsl.execute("DROP TABLE IF EXISTS item")
        dsl.execute(
            """
            CREATE TABLE item (
                id UUID PRIMARY KEY, name TEXT NOT NULL, category TEXT NOT NULL, rank BIGINT NOT NULL,
                created_at TIMESTAMPTZ NOT NULL, note TEXT
            )
            """.trimIndent(),
        )
        dsl.execute("CREATE INDEX item_name_idx ON item (lower(name), id)")
        dsl.execute("CREATE INDEX item_newest_idx ON item (created_at DESC, id DESC)")
    }

    @AfterAll
    fun stop() {
        connection.close()
        postgres.stop()
    }

    @Test
    fun `pages add up to exactly the unpaged list for every sort and page size`() {
        // given: 200 rows with many equal names, ranks and timestamps (also equal to the microsecond)
        insertRandom(ROWS)
        listings.forEach { listing ->
            listOf(null, "b").forEach { onlyCategory ->
                val expected = unpaged(listing, onlyCategory)
                // The category filter leaves fewer than 100 rows, so limits at the list size are covered too.
                val limits = listOf(1, 3, 50, 100, expected.size - 1, expected.size, expected.size + 1)
                limits.filter { it in 1..PageRequest.MAX_LIMIT }.distinct().forEach { limit ->
                    // when
                    val walked = walk(listing, limit, onlyCategory)
                    // then
                    withClue("${listing.name}, category $onlyCategory, limit $limit") {
                        walked.flatten() shouldBe expected
                        walked.forEach { it.shouldNotBeEmpty() }
                        walked.size shouldBe (expected.size + limit - 1) / limit
                    }
                }
            }
        }
    }

    @Test
    fun `an empty list is one empty page without a cursor`() {
        val page = byName.fetch(PageRequest.first()) { keys -> query(keys, DSL.noCondition()) }

        page.items shouldBe emptyList()
        page.next shouldBe null
    }

    @Test
    fun `changes between pages never repeat or skip a row that stayed unchanged`() {
        listings.forEach { listing ->
            // given
            createTable()
            val initial = insertRandom(ROWS)
            val changed = mutableSetOf<UUID>()
            val seen = mutableListOf<UUID>()
            var request = PageRequest.first(LIMIT)
            // when: rows are added, deleted and re-sorted after every page
            while (true) {
                val page = listing.fetch(request) { keys -> query(keys, DSL.noCondition()) }
                seen += page.items.map { it.get(id)!! }
                insertRandom(random.nextInt(0, 5))
                val all =
                    dsl
                        .select(id)
                        .from(item)
                        .fetch(id)
                        .filterNotNull()
                all.shuffled(random).take(2).forEach { victim ->
                    changed += victim
                    if (random.nextBoolean()) {
                        dsl.deleteFrom(item).where(id.eq(victim)).execute()
                    } else {
                        dsl
                            .update(
                                item,
                            ).set(rank, random.nextLong(0, 5))
                            .set(name, randomName())
                            .where(id.eq(victim))
                            .execute()
                    }
                }
                request = PageRequest.of(LIMIT, (page.next ?: break).value)
            }
            // then
            withClue(listing.name) {
                // Only a row whose sort key changed may come twice (the web app removes such repeats).
                val unchangedSeen = seen.filterNot { it in changed }
                unchangedSeen.toSet().size shouldBe unchangedSeen.size
                seen shouldContainAll (initial - changed)
            }
        }
    }

    @Test
    fun `refuses a cursor from another filter, another list or with a forged value`() {
        insertRandom(30)
        val next = byName.fetch(PageRequest.first(5)) { keys -> query(keys, DSL.noCondition()) }.next!!

        val otherFilter = PageRequest.of(5, next.value)
        shouldThrow<InvalidPageRequestException> {
            byName.fetch(otherFilter, mapOf("category" to "b")) { keys -> query(keys, category.eq("b")) }
        }.code shouldBe "paging.cursor-invalid"
        shouldThrow<InvalidPageRequestException> {
            newestFirst.fetch(otherFilter) { keys -> query(keys, DSL.noCondition()) }
        }
        val forged = next.value.substringBeforeLast('.') + "." + base64("not-a-uuid")
        shouldThrow<InvalidPageRequestException> {
            byName.fetch(PageRequest.of(5, forged)) { keys -> query(keys, DSL.noCondition()) }
        }
        val forgedTime =
            newestFirst
                .fetch(PageRequest.first(5)) { keys -> query(keys, DSL.noCondition()) }
                .next!!
                .value
                .split('.')
                .let { parts -> (parts.take(2) + base64("12.5") + parts.drop(3)).joinToString(".") }
        shouldThrow<InvalidPageRequestException> {
            newestFirst.fetch(PageRequest.of(5, forgedTime)) { keys -> query(keys, DSL.noCondition()) }
        }
    }

    @Test
    fun `refuses a sort key that is known to be nullable`() {
        val nullable: Field<String?> = DSL.field(DSL.name("item", "note"), SQLDataType.CLOB.nullable(true))

        shouldThrow<IllegalArgumentException> { SortKey.string("note", nullable) }
        SortKey.string("note", nullable, nullsExcludedByFilter = true).name shouldBe "note"
    }

    @Test
    fun `fails loudly instead of skipping rows when a sort key is NULL`() {
        insertRandom(5)
        dsl.update(item).set(note, null as String?).execute()
        // An expression: its nullability is unknown until rows are read.
        val byNote = KeysetListing("by-note", SortKey.string("note", lower(note)), SortKey.uuid("id", id))

        shouldThrow<IllegalStateException> {
            byNote.fetch(
                PageRequest.first(10),
            ) { keys -> query(keys, DSL.noCondition()) }
        }
    }

    @Test
    fun `reads later pages from the index without sorting`() {
        // given
        insertRandom(PLAN_ROWS)
        dsl.execute("ANALYZE item")
        listOf(byName, newestFirst).forEach { listing ->
            val next = listing.fetch(PageRequest.first(LIMIT)) { keys -> query(keys, DSL.noCondition()) }.next!!
            val select = listing.select(PageRequest.of(LIMIT, next.value)) { keys -> query(keys, DSL.noCondition()) }
            // when
            val plan =
                dsl.fetch("EXPLAIN " + select.getSQL(org.jooq.conf.ParamType.INLINED)).joinToString("\n") {
                    it.get(0).toString()
                }
            // then
            withClue(plan) {
                plan shouldContain "Index"
                plan shouldNotContain "Sort"
                plan shouldNotContain "Seq Scan"
            }
        }
    }

    @Test
    fun `keeps cursors short enough and opaque`() {
        insertRandom(3)
        dsl.update(item).set(name, "Ä".repeat(100)).execute()

        val next = byName.fetch(PageRequest.first(1)) { keys -> query(keys, DSL.noCondition()) }.next!!

        (next.value.length <= PageCursor.MAX_LENGTH) shouldBe true
        next.value shouldNotContain "Ä"
    }

    private fun walk(
        listing: KeysetListing,
        limit: Int,
        onlyCategory: String?,
    ): List<List<UUID>> {
        val pages = mutableListOf<List<UUID>>()
        var request = PageRequest.first(limit)
        while (true) {
            val page =
                listing.fetch(
                    request,
                    mapOf("category" to onlyCategory),
                ) { keys -> query(keys, categoryCondition(onlyCategory)) }
            pages += page.items.map { it.get(id)!! }
            request = PageRequest.of(limit, (page.next ?: return pages).value)
        }
    }

    private fun unpaged(
        listing: KeysetListing,
        onlyCategory: String?,
    ): List<UUID> =
        dsl
            .select(id)
            .from(item)
            .where(categoryCondition(onlyCategory))
            .orderBy(listing.orderBy)
            .fetch(id)
            .filterNotNull()

    private fun query(
        keys: List<Field<*>>,
        condition: Condition,
    ) = dsl.select(listOf(id) + keys).from(item).where(condition)

    private fun categoryCondition(onlyCategory: String?): Condition =
        onlyCategory?.let { category.eq(it) } ?: DSL.noCondition()

    private fun insertRandom(count: Int): List<UUID> =
        List(count) {
            val rowId = UUID.randomUUID()
            dsl
                .insertInto(item)
                .set(id, rowId)
                .set(name, randomName())
                .set(category, listOf("a", "b", "c").random(random))
                .set(rank, random.nextLong(0, 5))
                .set(createdAt, BASE.plusNanos(random.nextLong(0, 4) * 1_000L + random.nextLong(0, 3) * 1_000_000_000L))
                .set(note, if (random.nextBoolean()) null else "n")
                .execute()
            rowId
        }

    private fun randomName(): String = listOf("Anna", "anna", "Ärger", "Bob", "bob ", "Zoë").random(random)

    private fun base64(text: String) = Base64.getUrlEncoder().withoutPadding().encodeToString(text.toByteArray())

    private companion object {
        const val ROWS = 200
        const val PLAN_ROWS = 5000
        const val LIMIT = 10
        val BASE: OffsetDateTime = OffsetDateTime.of(2026, 12, 20, 12, 0, 0, 0, ZoneOffset.UTC)
    }
}
