package io.projectmagnest.core.content.adapter.inbound.rest

import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import io.projectmagnest.core.content.elementsList
import io.projectmagnest.core.content.idList
import io.projectmagnest.core.content.ids
import io.projectmagnest.core.storage.api.DiskState
import io.projectmagnest.core.storage.api.DiskStatus
import io.projectmagnest.core.testing.ComponentTest
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import java.time.Duration
import java.time.Instant
import java.util.UUID

@ComponentTest
class TrashComponentTest : ContentComponentTestBase() {
    private fun trash(
        user: UUID,
        vararg items: UUID,
    ) = api.post(user, "/api/v1/items/trash", ids(*items)).andExpect { status { isNoContent() } }

    private fun restore(
        user: UUID,
        vararg items: UUID,
    ) = api.post(user, "/api/v1/items/restore", ids(*items)).andExpect { status { isNoContent() } }

    private fun deleteForever(
        user: UUID,
        vararg items: UUID,
    ) = api.post(user, "/api/v1/trash/items/deletion", ids(*items)).andExpect { status { isNoContent() } }

    private fun collectionIds(user: UUID) = api.getJson(user, "/api/v1/collections")["items"].idList()

    private fun addedAt(
        collection: UUID,
        item: UUID,
    ): Instant? =
        dsl
            .fetchValue(
                "SELECT added_at FROM content.collection_item WHERE collection_id = ? AND item_id = ?",
                collection,
                item,
            )?.let { (it as java.time.OffsetDateTime).toInstant() }

    @Test
    @Tag("CORE-TRASH-1")
    fun `moved images leave the library, collections, covers and counts at once, and undo puts them back exactly`() {
        val skies = api.createCollection(mark, "Skies")
        val moons = api.createCollection(mark, "Moons")
        val (a, b, c) = saveAll(mark, "a", "b", "c", collectionId = skies)
        api.post(mark, "/api/v1/collections/$moons/items", """{"items":[{"itemId":"$a"}]}""")
        val placeOfA = addedAt(skies, a)

        api.post(mark, "/api/v1/items/collection-count", ids(a, b)).andExpect { jsonPath("$.count") { value(2) } }
        trash(mark, a, b)

        api.walk(mark, "/api/v1/library/items") shouldContainExactly listOf(c)
        api.walk(mark, "/api/v1/collections/$skies/items") shouldContainExactly listOf(c)
        api.walk(mark, "/api/v1/collections/$moons/items").shouldBeEmpty()
        val skiesNow = api.getJson(mark, "/api/v1/collections/$skies")
        skiesNow["imageCount"].asLong() shouldBe 1
        skiesNow["newestImages"].idList() shouldContainExactly listOf(c)
        api.getJson(mark, "/api/v1/library/counts")["images"].asLong() shouldBe 1
        api.get(mark, "/api/v1/items/$a").andExpect { status { isNotFound() } }

        restore(mark, a, b)

        api.walk(mark, "/api/v1/library/items") shouldContainExactly listOf(c, b, a)
        api.walk(mark, "/api/v1/collections/$skies/items") shouldContainExactly listOf(c, b, a)
        api.walk(mark, "/api/v1/collections/$moons/items") shouldContainExactly listOf(a)
        addedAt(skies, a) shouldBe placeOfA
        api.getJson(mark, "/api/v1/trash")["images"].asLong() shouldBe 0
    }

    @Test
    @Tag("CORE-TRASH-2")
    fun `the trash lists only the user's own entries, last deleted first, with their dates and counts`() {
        val (a, b, c) = saveAll(mark, "a", "b", "c")
        val (theirs) = saveAll(anna, "x")
        val skies = api.createCollection(mark, "Skies")
        api.post(mark, "/api/v1/collections/$skies/items", """{"items":[{"itemId":"$a"},{"itemId":"$b"}]}""")
        val old = api.createCollection(mark, "Old")
        trash(mark, a)
        clock.advance()
        trash(mark, c)
        clock.advance()
        api.mockDelete(mark, "/api/v1/collections/$old")
        clock.advance()
        api.mockDelete(mark, "/api/v1/collections/$skies")
        trash(anna, theirs)

        api.walkTrashedImages(mark, limit = 1) shouldContainExactly listOf(c, a)
        api.walk(mark, "/api/v1/trash/collections", limit = 1) shouldContainExactly listOf(skies, old)
        api.walkTrashedImages(anna) shouldContainExactly listOf(theirs)
        api.walk(anna, "/api/v1/trash/collections").shouldBeEmpty()

        val summary = api.getJson(mark, "/api/v1/trash")
        summary["days"].asInt() shouldBe 30
        summary["images"].asLong() shouldBe 2
        summary["collections"].asLong() shouldBe 2

        val first = api.getJson(mark, "/api/v1/trash/items")["items"].elementsList().first()
        first["image"]["id"].asString() shouldBe c.toString()
        val deletedAt = Instant.parse(first["deletedAt"].asString())
        Instant.parse(first["purgeAt"].asString()) shouldBe deletedAt.plus(Duration.ofDays(30))
        val collection = api.getJson(mark, "/api/v1/trash/collections")["items"].elementsList().first()
        collection["name"].asString() shouldBe "Skies"
        // a is in the trash itself, so only b counts and makes the cover.
        collection["imageCount"].asLong() shouldBe 1
        collection["newestImages"].idList() shouldContainExactly listOf(b)
    }

    @Test
    @Tag("CORE-TRASH-2")
    fun `an image in the trash can be looked at, but not changed, downloaded or added to a collection`() {
        val skies = api.createCollection(mark, "Skies")
        val gone = api.createCollection(mark, "Gone")
        val (a) = saveAll(mark, "a", collectionId = skies)
        api.post(mark, "/api/v1/collections/$gone/items", """{"items":[{"itemId":"$a"}]}""")
        api.mockDelete(mark, "/api/v1/collections/$gone")
        trash(mark, a)

        val detail = api.getJson(mark, "/api/v1/trash/items/$a")
        detail["image"]["id"].asString() shouldBe a.toString()
        detail["size"].asLong() shouldBe 1
        detail["collections"].elementsList().map { it["name"].asString() } shouldContainExactly listOf("Skies")
        Instant.parse(detail["purgeAt"].asString()) shouldBe
            Instant.parse(detail["deletedAt"].asString()).plus(Duration.ofDays(30))
        api.get(mark, "/api/v1/trash/items/$a/preview/medium").andExpect {
            status { isOk() }
            content { contentType("image/webp") }
        }
        api.get(mark, "/api/v1/trash/items/$a/preview/animated").andExpect { status { isNotFound() } }

        api.get(mark, "/api/v1/items/$a/file").andExpect { status { isNotFound() } }
        api.get(mark, "/api/v1/items/$a/download").andExpect { status { isNotFound() } }
        api.put(mark, "/api/v1/items/$a/details", """{"title":"New"}""").andExpect { status { isNotFound() } }
        api.post(mark, "/api/v1/collections/$skies/items", """{"items":[{"itemId":"$a"}]}""").andExpect {
            status { isNotFound() }
        }
        api.get(anna, "/api/v1/trash/items/$a").andExpect {
            status { isNotFound() }
            jsonPath("$.code") { value("content.item-not-found") }
        }
        api.get(anna, "/api/v1/trash/items/$a/preview/small").andExpect { status { isNotFound() } }
        restore(mark, a)
        api.get(mark, "/api/v1/trash/items/$a").andExpect { status { isNotFound() } }
    }

    @Test
    @Tag("CORE-TRASH-3")
    fun `a restored image skips collections in the trash or gone, and is Unsorted when none is left`() {
        val skies = api.createCollection(mark, "Skies")
        val gone = api.createCollection(mark, "Gone")
        val (a) = saveAll(mark, "a", collectionId = skies)
        val (b) = saveAll(mark, "b", collectionId = gone)
        trash(mark, a, b)
        api.mockDelete(mark, "/api/v1/collections/$skies")
        api.mockDelete(mark, "/api/v1/collections/$gone")
        api.mockDelete(mark, "/api/v1/trash/collections/$gone").andExpect { status { isNoContent() } }

        restore(mark, a, b)

        api.walk(mark, "/api/v1/library/unsorted/items") shouldContainExactlyInAnyOrder listOf(a, b)
        api.getJson(mark, "/api/v1/items/$a")["collections"].elementsList().shouldBeEmpty()

        // Restoring the collection later brings back what was in it.
        api.post(mark, "/api/v1/collections/$skies/restore", "").andExpect { status { isOk() } }
        api.walk(mark, "/api/v1/collections/$skies/items") shouldContainExactly listOf(a)
        api.walk(mark, "/api/v1/library/unsorted/items") shouldContainExactly listOf(b)
    }

    @Test
    @Tag("CORE-TRASH-3")
    fun `a restored collection holds its images again unless they were deleted forever, under a free name`() {
        val autumn = api.createCollection(mark, "Autumn palette")
        val (a, b) = saveAll(mark, "a", "b", collectionId = autumn)
        api.mockDelete(mark, "/api/v1/collections/$autumn")
        trash(mark, b)
        deleteForever(mark, b)
        api.createCollection(mark, "Autumn palette")

        api.post(mark, "/api/v1/collections/$autumn/restore", "").andExpect {
            status { isOk() }
            jsonPath("$.name") { value("Autumn palette 2") }
            jsonPath("$.imageCount") { value(1) }
        }
        api.walk(mark, "/api/v1/collections/$autumn/items") shouldContainExactly listOf(a)
        api.getJson(mark, "/api/v1/trash")["collections"].asLong() shouldBe 0
    }

    @Test
    @Tag("CORE-TRASH-4")
    fun `images are deleted forever only from the user's own trash, and files go unless another item uses them`() {
        val (a, b, live) = saveAll(mark, "a", "shared", "live")
        val (annasCopy, annasOther) = saveAll(anna, "shared", "other")
        trash(mark, a, b)
        trash(anna, annasOther)
        val filesBefore = storage.stored.size

        deleteForever(mark, a, b, live, annasOther)

        api.walkTrashedImages(mark).shouldBeEmpty()
        api.walk(mark, "/api/v1/library/items") shouldContainExactly listOf(live)
        api.walkTrashedImages(anna) shouldContainExactly listOf(annasOther)
        api.get(anna, "/api/v1/items/$annasCopy/file").andExpect { status { isOk() } }
        // "a" is gone from storage; "shared" stays because Anna's copy uses the same stored file.
        storage.stored.size shouldBe filesBefore - 1
        storage.releaseRequests.size shouldBe 2

        api.post(mark, "/api/v1/trash/items/deletion", """{"itemIds":[]}""").andExpect {
            status { isUnprocessableContent() }
            jsonPath("$.code") { value("content.too-many-items") }
        }
    }

    @Test
    @Tag("CORE-TRASH-4")
    fun `deleting a collection forever never deletes its images, and only from the trash`() {
        val skies = api.createCollection(mark, "Skies")
        val (a) = saveAll(mark, "a", collectionId = skies)
        api.mockDelete(mark, "/api/v1/trash/collections/$skies").andExpect {
            status { isNotFound() }
            jsonPath("$.code") { value("content.collection-not-found") }
        }
        api.mockDelete(mark, "/api/v1/collections/$skies")
        api.mockDelete(anna, "/api/v1/trash/collections/$skies").andExpect { status { isNotFound() } }

        api.mockDelete(mark, "/api/v1/trash/collections/$skies").andExpect { status { isNoContent() } }

        api.walk(mark, "/api/v1/library/unsorted/items") shouldContainExactly listOf(a)
        api.post(mark, "/api/v1/collections/$skies/restore", "").andExpect { status { isNotFound() } }
        storage.releaseRequests.shouldBeEmpty()
    }

    @Test
    @Tag("CORE-TRASH-4")
    fun `emptying the trash deletes both tabs, also with a full disk, and leaves everything else`() {
        val skies = api.createCollection(mark, "Skies")
        val old = api.createCollection(mark, "Old")
        val (a, b, live) = saveAll(mark, "a", "b", "live", collectionId = skies)
        val (theirs) = saveAll(anna, "x")
        trash(mark, a, b)
        trash(anna, theirs)
        api.mockDelete(mark, "/api/v1/collections/$old")
        storage.disk = DiskStatus(DiskState.FULL, 0, 2_000_000_000_000)

        api.post(mark, "/api/v1/trash/emptying", "").andExpect { status { isNoContent() } }

        api.getJson(mark, "/api/v1/trash").let {
            it["images"].asLong() shouldBe 0
            it["collections"].asLong() shouldBe 0
        }
        api.walk(mark, "/api/v1/collections/$skies/items") shouldContainExactly listOf(live)
        collectionIds(mark) shouldContainExactly listOf(skies)
        api.walkTrashedImages(anna) shouldContainExactly listOf(theirs)
        storage.stored.size shouldBe 2
    }
}
