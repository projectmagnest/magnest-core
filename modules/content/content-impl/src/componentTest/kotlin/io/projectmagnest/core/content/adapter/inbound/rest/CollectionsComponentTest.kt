package io.projectmagnest.core.content.adapter.inbound.rest

import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.projectmagnest.core.content.elementsList
import io.projectmagnest.core.content.idList
import io.projectmagnest.core.content.ids
import io.projectmagnest.core.testing.ComponentTest
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import java.time.Duration
import java.util.UUID

@ComponentTest
class CollectionsComponentTest : ContentComponentTestBase() {
    private fun add(
        collection: UUID,
        vararg items: UUID,
    ) = api.post(
        mark,
        "/api/v1/collections/$collection/items",
        """{"items":[${items.joinToString(",") { "{\"itemId\":\"$it\"}" }}]}""",
    )

    @Test
    @Tag("CORE-COL-1")
    fun `collections are listed newest addition first, empty ones by creation, each with count and six newest images`() {
        val (first, second, empty) =
            listOf("First", "Second", "Empty").map {
                clock.advance()
                api.createCollection(mark, it)
            }
        val images = saveAll(mark, "1", "2", "3", "4", "5", "6", "7", collectionId = first)
        clock.advance()
        val (other) = saveAll(mark, "8", collectionId = second)
        api.createCollection(anna, "Anna's")

        api.walk(mark, "/api/v1/collections", limit = 2) shouldContainExactly listOf(second, first, empty)
        val list = api.getJson(mark, "/api/v1/collections")["items"].elementsList()
        list[1]["name"].asString() shouldBe "First"
        list[1]["imageCount"].asLong() shouldBe 7
        list[1]["newestImages"].idList() shouldContainExactly images.reversed().take(6)
        list[0]["newestImages"].idList() shouldContainExactly listOf(other)
        list[2]["newestImages"].size() shouldBe 0

        clock.advance(Duration.ofMinutes(1))
        add(empty, images.first())
        api.walk(mark, "/api/v1/collections") shouldContainExactly listOf(empty, second, first)
    }

    @Test
    @Tag("CORE-COL-2")
    fun `a new collection has only a name and is empty`() {
        api.post(mark, "/api/v1/collections", """{"name":"  Night skies "}""").andExpect {
            status { isCreated() }
            jsonPath("$.name") { value("Night skies") }
            jsonPath("$.imageCount") { value(0) }
            jsonPath("$.description") { doesNotExist() }
        }
    }

    @Test
    @Tag("CORE-COL-3")
    fun `names are required, short, unique per user ignoring case and the trash, and not built-in`() {
        api.post(mark, "/api/v1/collections", """{"name":"   "}""").andExpect {
            status { isUnprocessableContent() }
            jsonPath("$.code") { value("content.collection-name-invalid") }
        }
        api.post(mark, "/api/v1/collections", """{"name":"${"x".repeat(101)}"}""").andExpect {
            jsonPath("$.code") { value("content.collection-name-invalid") }
        }
        api.post(mark, "/api/v1/collections", """{"name":"${"x".repeat(100)}"}""").andExpect { status { isCreated() } }
        listOf("Unsorted", "magpie").forEach { name ->
            api.post(mark, "/api/v1/collections", """{"name":"$name"}""").andExpect {
                jsonPath("$.code") { value("content.collection-name-reserved") }
            }
        }
        val skies = api.createCollection(mark, "Night skies")
        api.post(mark, "/api/v1/collections", """{"name":"night SKIES"}""").andExpect {
            status { isConflict() }
            jsonPath("$.code") { value("content.collection-name-taken") }
        }
        api.post(anna, "/api/v1/collections", """{"name":"Night skies"}""").andExpect { status { isCreated() } }

        api.mockDelete(mark, "/api/v1/collections/$skies")
        api.post(mark, "/api/v1/collections", """{"name":"Night skies"}""").andExpect { status { isCreated() } }
    }

    @Test
    @Tag("CORE-COL-4")
    fun `a collection shows its images newest addition first, only to its owner`() {
        val skies = api.createCollection(mark, "Skies")
        val (a, b) = saveAll(mark, "a", "b")
        clock.advance()
        add(skies, b)
        clock.advance()
        add(skies, a)

        api.walk(mark, "/api/v1/collections/$skies/items", limit = 1) shouldContainExactly listOf(a, b)
        api.getJson(mark, "/api/v1/collections/$skies/items")["items"][0]["addedAt"].asString() shouldBe
            "2026-12-01T10:00:04Z"
        api.get(anna, "/api/v1/collections/$skies").andExpect {
            status { isNotFound() }
            jsonPath("$.code") { value("content.collection-not-found") }
        }
        api.get(anna, "/api/v1/collections/$skies/items").andExpect { status { isNotFound() } }
    }

    @Test
    @Tag("CORE-COL-5")
    fun `a collection is renamed, also in case only, and described`() {
        val skies = api.createCollection(mark, "Night skies")
        api.createCollection(mark, "Moons")

        api.put(mark, "/api/v1/collections/$skies", """{"name":"Night Skies","description":" Stars "}""").andExpect {
            status { isOk() }
            jsonPath("$.name") { value("Night Skies") }
            jsonPath("$.description") { value("Stars") }
        }
        api.put(mark, "/api/v1/collections/$skies", """{"name":"moons"}""").andExpect { status { isConflict() } }
        api
            .put(mark, "/api/v1/collections/$skies", """{"name":"x","description":"${"d".repeat(2001)}"}""")
            .andExpect { jsonPath("$.code") { value("content.collection-description-invalid") } }
        api.put(anna, "/api/v1/collections/$skies", """{"name":"Mine"}""").andExpect { status { isNotFound() } }
    }

    @Test
    @Tag("CORE-COL-6")
    @Tag("CORE-LIB-4")
    fun `images are taken out without losing them, and undo puts them back at their old place`() {
        val skies = api.createCollection(mark, "Skies")
        val moons = api.createCollection(mark, "Moons")
        val (a, b, c) = saveAll(mark, "a", "b", "c", collectionId = skies)
        add(moons, b)

        val removed = api.read(api.post(mark, "/api/v1/collections/$skies/items/removal", ids(b, c, UUID.randomUUID())))
        removed["items"].elementsList().map { it["itemId"].asString() }.toSet() shouldBe setOf("$b", "$c")
        api.walk(mark, "/api/v1/collections/$skies/items") shouldContainExactly listOf(a)
        api.walk(mark, "/api/v1/library/items") shouldContainExactly listOf(c, b, a)
        api.walk(mark, "/api/v1/collections/$moons/items") shouldContainExactly listOf(b)
        api.walk(mark, "/api/v1/library/unsorted/items") shouldContainExactly listOf(c)

        clock.advance(Duration.ofMinutes(5))
        api.post(mark, "/api/v1/collections/$skies/items", """{"items":${removed["items"]}}""").andExpect {
            status { isNoContent() }
        }
        api.walk(mark, "/api/v1/collections/$skies/items") shouldContainExactly listOf(c, b, a)
    }

    @Test
    @Tag("CORE-LIB-4")
    @Tag("CORE-ITEM-4")
    fun `adding never takes images out of other collections, keeps their place and refuses others' images`() {
        val skies = api.createCollection(mark, "Skies")
        val moons = api.createCollection(mark, "Moons")
        val (a, b) = saveAll(mark, "a", "b", collectionId = skies)
        clock.advance()
        add(moons, a, b).andExpect { status { isNoContent() } }
        clock.advance()
        add(moons, a).andExpect { status { isNoContent() } }

        api.walk(mark, "/api/v1/collections/$skies/items") shouldContainExactly listOf(b, a)
        // Added in one request: the same time, so by id (as PostgreSQL orders UUIDs), and a kept its place.
        api.walk(mark, "/api/v1/collections/$moons/items") shouldContainExactly
            listOf(a, b).sortedByDescending { it.toString() }

        val annas = api.save(anna, "x")
        add(moons, annas).andExpect {
            status { isNotFound() }
            jsonPath("$.code") { value("content.item-not-found") }
        }
        add(UUID.randomUUID(), a).andExpect { jsonPath("$.code") { value("content.collection-not-found") } }
    }

    @Test
    @Tag("CORE-COL-7")
    fun `a collection in the trash disappears, its images stay and those in no other collection are unsorted`() {
        val skies = api.createCollection(mark, "Skies")
        val moons = api.createCollection(mark, "Moons")
        val (a, b) = saveAll(mark, "a", "b", collectionId = skies)
        add(moons, b)

        api.mockDelete(mark, "/api/v1/collections/$skies").andExpect { status { isNoContent() } }

        api.walk(mark, "/api/v1/collections") shouldContainExactly listOf(moons)
        api.get(mark, "/api/v1/collections/$skies").andExpect { status { isNotFound() } }
        api.walk(mark, "/api/v1/library/items") shouldContainExactly listOf(b, a)
        api.walk(mark, "/api/v1/library/unsorted/items") shouldContainExactly listOf(a)
        api.getJson(mark, "/api/v1/items/$b")["collections"].elementsList().map { it["name"].asString() } shouldBe
            listOf("Moons")
        api.mockDelete(anna, "/api/v1/collections/$moons").andExpect { status { isNotFound() } }
    }

    @Test
    @Tag("CORE-COL-7")
    @Tag("CORE-TRASH-1")
    fun `undo brings a collection back with its images, numbered if its name was taken meanwhile`() {
        val autumn = api.createCollection(mark, "Autumn palette")
        val (a) = saveAll(mark, "a", collectionId = autumn)
        api.mockDelete(mark, "/api/v1/collections/$autumn")
        api.createCollection(mark, "autumn palette")

        api.post(mark, "/api/v1/collections/$autumn/restore", "").andExpect {
            status { isOk() }
            jsonPath("$.name") { value("Autumn palette 2") }
            jsonPath("$.imageCount") { value(1) }
        }
        api.walk(mark, "/api/v1/collections/$autumn/items") shouldContainExactly listOf(a)
        api.walk(mark, "/api/v1/library/unsorted/items") shouldBe emptyList()

        api.post(mark, "/api/v1/collections/$autumn/restore", "").andExpect {
            status { isNotFound() }
            jsonPath("$.code") { value("content.collection-not-found") }
        }
        api.mockDelete(mark, "/api/v1/collections/$autumn")
        api.post(anna, "/api/v1/collections/$autumn/restore", "").andExpect { status { isNotFound() } }
    }
}
