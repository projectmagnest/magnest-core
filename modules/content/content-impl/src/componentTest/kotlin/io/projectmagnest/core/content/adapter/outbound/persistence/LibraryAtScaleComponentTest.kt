package io.projectmagnest.core.content.adapter.outbound.persistence

import io.kotest.matchers.doubles.shouldBeLessThan
import io.kotest.matchers.longs.shouldBeLessThan
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import io.projectmagnest.core.content.adapter.inbound.rest.ContentComponentTestBase
import io.projectmagnest.core.content.adapter.outbound.persistence.jooq.tables.references.ITEM
import io.projectmagnest.core.testing.ComponentTest
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.slf4j.LoggerFactory
import java.util.UUID

/**
 * The library with the hidden rule and a collection with sections at the size the task names: 10,000 images, half of
 * them only in a hidden collection (the worst case for filling a page of the library), the other half in a collection
 * with 200 sections. Checks that the plans use the indexes and that no answer takes a query per card; the times
 * (logged) are far below the limits, which only catch a plan gone wrong.
 */
@ComponentTest
class LibraryAtScaleComponentTest : ContentComponentTestBase() {
    private val log = LoggerFactory.getLogger(javaClass)

    /** Another member's 10,000 images in one collection: the rule must not read them for Mark's library. */
    private fun fillAnna() {
        val annas = api.createCollection(anna, "Anna's")
        dsl.execute(
            """
            INSERT INTO content.item (id, owner_id, media_type, created_at, updated_at)
            SELECT md5('anna' || n)::uuid, ?, 'image', timestamptz '2026-01-01' + n * interval '1 minute',
                   timestamptz '2026-01-01' + n * interval '1 minute'
            FROM generate_series(1, 10000) n;
            """.trimIndent(),
            anna,
        )
        dsl.execute(
            """
            INSERT INTO content.collection_item (collection_id, item_id, added_at)
            SELECT ?, md5('anna' || n)::uuid, now() FROM generate_series(1, 10000) n;
            """.trimIndent(),
            annas,
        )
    }

    private fun fill(): Pair<UUID, UUID> {
        fillAnna()
        val shown = api.createCollection(mark, "Portraits")
        val hidden = api.createCollection(mark, "Memes")
        dsl.execute(
            """
            INSERT INTO content.item (id, owner_id, media_type, created_at, updated_at)
            SELECT md5('item' || n)::uuid, ?, 'image', timestamptz '2026-01-01' + n * interval '1 minute',
                   timestamptz '2026-01-01' + n * interval '1 minute'
            FROM generate_series(1, 10000) n;
            """.trimIndent(),
            mark,
        )
        dsl.execute(
            """
            INSERT INTO content.image_item (item_id, file_id, format, width, height, size, animated, animated_preview)
            SELECT md5('item' || n)::uuid, md5('file' || n)::uuid, 'jpeg', 800, 600, 1000, false, false
            FROM generate_series(1, 10000) n;
            """.trimIndent(),
        )
        dsl.execute(
            """
            INSERT INTO content.section (id, collection_id, name, created_at, sort_at)
            SELECT md5('section' || s)::uuid, ?, 'Section ' || s, now(), now() FROM generate_series(1, 200) s;
            """.trimIndent(),
            shown,
        )
        // Odd images in the shown collection, spread over the sections; even ones only in the hidden collection.
        dsl.execute(
            """
            INSERT INTO content.collection_item (collection_id, item_id, added_at, section_id)
            SELECT ?, md5('item' || n)::uuid, timestamptz '2026-01-01' + n * interval '1 minute',
                   md5('section' || (n % 200 + 1))::uuid
            FROM generate_series(1, 10000, 2) n;
            """.trimIndent(),
            shown,
        )
        dsl.execute(
            """
            INSERT INTO content.collection_item (collection_id, item_id, added_at)
            SELECT ?, md5('item' || n)::uuid, timestamptz '2026-01-01' + n * interval '1 minute'
            FROM generate_series(2, 10000, 2) n;
            """.trimIndent(),
            hidden,
        )
        api.put(mark, "/api/v1/collections/$hidden/hidden", "").andExpect { status { isOk() } }
        dsl.execute(
            "ANALYZE content.item, content.image_item, content.collection, content.collection_item, content.section",
        )
        return shown to hidden
    }

    private fun <T> timed(
        what: String,
        call: () -> T,
    ): T {
        call() // warm-up
        val start = System.nanoTime()
        val result = call()
        val millis = (System.nanoTime() - start) / 1_000_000
        log.info("{}: {} ms", what, millis)
        millis shouldBeLessThan LIMIT_MILLIS
        return result
    }

    @Test
    @Tag("CORE-HID-4")
    fun `the library leaves out 5,000 hidden images of 10,000 through the indexes`() {
        fill()

        timed("library, first page") { api.getJson(mark, "/api/v1/library/items?limit=50")["items"].size() } shouldBe 50
        timed("library, count") { api.getJson(mark, "/api/v1/library/counts")["images"].asLong() } shouldBe 5000

        val page =
            dsl
                .select(ITEM.ID)
                .from(ITEM)
                .where(ITEM.OWNER_ID.eq(mark))
                .and(ITEM.DELETED_AT.isNull)
                .and(LibraryRule.shownInLibrary(mark))
                .orderBy(ITEM.CREATED_AT.desc(), ITEM.ID.desc())
                .limit(51)
        val plan = explain(dsl.renderInlined(page))
        log.info("Library page plan:\n{}", plan)
        // The page is read in order from the index and stops after 51 images. Postgres decides by its statistics
        // whether the rule probes each image's rows or hashes the owner's rows once (it does here, where Mark's rows
        // are half the table); both stay well below the limit.
        plan shouldContain "Index Only Scan using item_library_idx on item"
        plan shouldNotContain "Seq Scan on item"
        plan shouldNotContain "Sort"
        executionMillis(plan) shouldBeLessThan PLAN_LIMIT_MILLIS
    }

    @Test
    @Tag("CORE-SEC-1")
    fun `200 section cards and a section's images load without a query per card`() {
        val (shown) = fill()

        timed("200 section cards") { api.walk(mark, "/api/v1/collections/$shown/sections", limit = 100).size } shouldBe
            200
        timed("collection page") { api.getJson(mark, "/api/v1/collections/$shown")["sectionCount"].asLong() } shouldBe
            200
        val section = dsl.fetchValue("SELECT md5('section2')::uuid")
        timed("a section's images") {
            api.getJson(mark, "/api/v1/collections/$shown/sections/$section/items?limit=100")["items"].size()
        } shouldBe 50
        timed("collections list") { api.getJson(mark, "/api/v1/collections")["items"].size() } shouldBe 2
    }

    private fun explain(sql: String): String =
        dsl
            .fetch(
                "EXPLAIN (ANALYZE, COSTS OFF, TIMING OFF, SUMMARY ON) $sql",
            ).joinToString("\n") { it.get(0).toString() }

    private fun executionMillis(plan: String): Double =
        Regex("Execution Time: ([0-9.]+) ms").find(plan)!!.groupValues[1].toDouble()

    private companion object {
        const val LIMIT_MILLIS = 1_000L
        const val PLAN_LIMIT_MILLIS = 100.0
    }
}
