package io.projectmagnest.core.content.adapter.inbound.rest

import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.projectmagnest.core.content.ids
import io.projectmagnest.core.testing.ComponentTest
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test

@ComponentTest
class LibraryComponentTest : ContentComponentTestBase() {
    @Test
    @Tag("CORE-LIB-1")
    fun `the library holds every own image newest first, in or out of collections, never someone else's`() {
        val skies = api.createCollection(mark, "Skies")
        val (a, b) = saveAll(mark, "a", "b")
        val (c) = saveAll(mark, "c", collectionId = skies)
        saveAll(anna, "x")

        api.walk(mark, "/api/v1/library/items") shouldContainExactly listOf(c, b, a)
        api.getJson(mark, "/api/v1/library/counts").let {
            it["images"].asLong() shouldBe 3
            it["unsorted"].asLong() shouldBe 2
        }
    }

    @Test
    @Tag("CORE-LIB-1")
    fun `images saved in the same instant are listed in parts without repeats or gaps`() {
        val saved = (1..7).map { api.save(mark, "same-$it") }

        val listed = api.walk(mark, "/api/v1/library/items", limit = 3)

        listed.toSet() shouldBe saved.toSet()
        listed.size shouldBe 7
        // Same time: by id, as PostgreSQL compares UUIDs (bytes, i.e. their hex text), descending.
        listed shouldBe saved.sortedByDescending { it.toString() }
    }

    @Test
    @Tag("CORE-LIB-1")
    fun `a wrong cursor is refused`() {
        api.get(mark, "/api/v1/library/items?after=nonsense").andExpect {
            status { isBadRequest() }
            jsonPath("$.code") { value("paging.cursor-invalid") }
        }
    }

    @Test
    @Tag("CORE-LIB-2")
    fun `a new user's library is empty`() {
        api.getJson(mark, "/api/v1/library/items")["items"].size() shouldBe 0
        api.getJson(mark, "/api/v1/library/counts")["images"].asLong() shouldBe 0
    }

    @Test
    @Tag("CORE-COL-8")
    fun `Unsorted holds images in no collection, and they leave it when added and return when removed`() {
        val skies = api.createCollection(mark, "Skies")
        val (a, b, c) = saveAll(mark, "a", "b", "c")
        api.walk(mark, "/api/v1/library/unsorted/items") shouldContainExactly listOf(c, b, a)

        api.post(mark, "/api/v1/collections/$skies/items", """{"items":[{"itemId":"$b"}]}""")
        api.walk(mark, "/api/v1/library/unsorted/items") shouldContainExactly listOf(c, a)
        api.getJson(mark, "/api/v1/library/counts")["unsorted"].asLong() shouldBe 2

        api.post(mark, "/api/v1/collections/$skies/items/removal", ids(b))
        api.walk(mark, "/api/v1/library/unsorted/items") shouldContainExactly listOf(c, b, a)
    }

    @Test
    @Tag("CORE-LIB-4")
    fun `moving several images to the trash hides them everywhere and the count says how many were in collections`() {
        val skies = api.createCollection(mark, "Skies")
        val (a, b) = saveAll(mark, "a", "b", collectionId = skies)
        val (c) = saveAll(mark, "c")
        api.post(mark, "/api/v1/items/collection-count", ids(a, b, c)).andExpect { jsonPath("$.count") { value(2) } }

        api.post(mark, "/api/v1/items/trash", ids(a, c)).andExpect { status { isNoContent() } }

        api.walk(mark, "/api/v1/library/items") shouldContainExactly listOf(b)
        api.walk(mark, "/api/v1/library/unsorted/items") shouldBe emptyList()
        api.walk(mark, "/api/v1/collections/$skies/items") shouldContainExactly listOf(b)
        api.getJson(mark, "/api/v1/collections/$skies")["imageCount"].asLong() shouldBe 1
        api.getJson(mark, "/api/v1/library/counts")["images"].asLong() shouldBe 1
    }

    @Test
    @Tag("CORE-LIB-4")
    fun `nothing happens to another user's images, and the number of images at once is limited`() {
        val annas = api.save(anna, "x")
        api.post(mark, "/api/v1/items/trash", ids(annas)).andExpect { status { isNoContent() } }
        api.getJson(anna, "/api/v1/library/counts")["images"].asLong() shouldBe 1

        api.post(mark, "/api/v1/items/trash", """{"itemIds":[]}""").andExpect {
            status { isUnprocessableContent() }
            jsonPath("$.code") { value("content.too-many-items") }
        }
        val tooMany = (1..501).map { java.util.UUID.randomUUID() }.toTypedArray()
        api.post(mark, "/api/v1/items/trash", ids(*tooMany)).andExpect { status { isUnprocessableContent() } }
    }
}
