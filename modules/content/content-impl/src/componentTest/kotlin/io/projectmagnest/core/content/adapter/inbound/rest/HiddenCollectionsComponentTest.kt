package io.projectmagnest.core.content.adapter.inbound.rest

import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import io.projectmagnest.core.content.elementsList
import io.projectmagnest.core.content.ids
import io.projectmagnest.core.testing.ComponentTest
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import tools.jackson.databind.JsonNode
import java.util.UUID

@ComponentTest
class HiddenCollectionsComponentTest : ContentComponentTestBase() {
    private fun hidden(collection: UUID) = "/api/v1/collections/$collection/hidden"

    private fun hide(
        collection: UUID,
        user: UUID = mark,
    ) = api.put(user, hidden(collection), "")

    private fun show(
        collection: UUID,
        user: UUID = mark,
    ) = api.mockDelete(user, hidden(collection))

    private fun library(user: UUID = mark) = api.walk(user, "/api/v1/library/items")

    private fun libraryCount(user: UUID = mark) = api.getJson(user, "/api/v1/library/counts")["images"].asLong()

    private fun add(
        collection: UUID,
        vararg items: UUID,
    ) = api.post(
        mark,
        "/api/v1/collections/$collection/items",
        """{"items":[${items.joinToString(",") { """{"itemId":"$it"}""" }}]}""",
    )

    private fun neighbours(
        id: UUID,
        query: String,
    ): List<Any?> {
        val item = api.getJson(mark, "/api/v1/items/$id?$query")

        fun text(name: String) = item[name]?.takeUnless { it.isNull }?.asString()
        return listOf(text("previousId"), text("nextId"), item["position"]?.asLong(), item["count"]?.asLong())
    }

    private fun JsonNode?.absent() = this == null || isNull

    @Test
    @Tag("CORE-HID-1")
    @Tag("CORE-HID-4")
    fun `hiding takes out the images every shown collection lacks, at once, and counts only those`() {
        val memes = api.createCollection(mark, "Memes")
        val skies = api.createCollection(mark, "Skies")
        val (onlyMeme, alsoSky, loose) = saveAll(mark, "only meme", "also sky", "loose", collectionId = null)
        add(memes, onlyMeme, alsoSky)
        add(skies, alsoSky)

        api.read(hide(memes).andExpect { status { isOk() } })["images"].asLong() shouldBe 1

        library() shouldContainExactly listOf(loose, alsoSky)
        libraryCount() shouldBe 2
        // Unsorted never had them: they are in a collection.
        api.getJson(mark, "/api/v1/library/counts")["unsorted"].asLong() shouldBe 1
        // Inside the hidden collection everything is as usual (CORE-HID-3).
        api.walk(mark, "/api/v1/collections/$memes/items") shouldContainExactlyInAnyOrder listOf(alsoSky, onlyMeme)
        api.getJson(mark, "/api/v1/collections/$memes").let {
            it["hidden"].asBoolean() shouldBe true
            it["imageCount"].asLong() shouldBe 2
        }
        api.getJson(mark, "/api/v1/collections/$skies")["hidden"].asBoolean() shouldBe false
        api.getJson(mark, "/api/v1/collection-names").elementsList().associate {
            it["name"].asString() to !it["hidden"].absent()
        } shouldBe mapOf("Memes" to true, "Skies" to false)
        // Hiding again changes nothing.
        api.read(hide(memes))["images"].asLong() shouldBe 0
    }

    @Test
    @Tag("CORE-HID-4")
    fun `an image in a hidden collection and a collection in the trash stays hidden, trashed collections count neither way`() {
        val memes = api.createCollection(mark, "Memes")
        val old = api.createCollection(mark, "Old")
        val (a) = saveAll(mark, "a")
        add(memes, a)
        add(old, a)
        hide(memes)
        library() shouldContainExactly listOf(a)

        api.mockDelete(mark, "/api/v1/collections/$old").andExpect { status { isNoContent() } }
        library() shouldContainExactly emptyList()

        // A hidden collection in the trash hides nothing: its image is in no collection, Unsorted and the library.
        api.mockDelete(mark, "/api/v1/collections/$memes")
        library() shouldContainExactly listOf(a)
        api.getJson(mark, "/api/v1/library/counts")["unsorted"].asLong() shouldBe 1
    }

    @Test
    @Tag("CORE-HID-2")
    fun `showing brings the images back in their place by the date saved`() {
        val memes = api.createCollection(mark, "Memes")
        val (a, b, c) = saveAll(mark, "a", "b", "c")
        add(memes, b)
        api.read(hide(memes))["images"].asLong() shouldBe 1
        library() shouldContainExactly listOf(c, a)

        api.read(show(memes).andExpect { status { isOk() } })["images"].asLong() shouldBe 1

        library() shouldContainExactly listOf(c, b, a)
        libraryCount() shouldBe 3
        api.getJson(mark, "/api/v1/collections/$memes")["hidden"].asBoolean() shouldBe false
        api.read(show(memes))["images"].asLong() shouldBe 0
    }

    @Test
    @Tag("CORE-HID-4")
    fun `the library's previous and next skip hidden images, a hidden collection moves through its own`() {
        val memes = api.createCollection(mark, "Memes")
        val (a, b, c) = saveAll(mark, "a", "b", "c")
        add(memes, b)
        clock.advance()
        add(memes, c)
        hide(memes)

        neighbours(a, "in=library") shouldBe listOf(null, null, 1L, 1L)
        neighbours(b, "in=collection&collectionId=$memes") shouldBe listOf(c.toString(), null, 2L, 2L)
    }

    @Test
    @Tag("CORE-HID-5")
    fun `an image saved only into a hidden collection is not in the library, its duplicate links into the collection`() {
        val memes = api.createCollection(mark, "Memes")
        hide(memes)
        clock.advance()
        val meme = api.save(mark, "meme", memes)
        library() shouldContainExactly emptyList()
        libraryCount() shouldBe 0

        api.upload(mark, "meme").andExpect { status { isOk() } }.let { api.read(it)["duplicateOf"] }.let {
            it["itemId"].asString() shouldBe meme.toString()
            it["collectionId"].asString() shouldBe memes.toString()
        }
        show(memes)
        api.read(api.upload(mark, "meme"))["duplicateOf"]["collectionId"].absent() shouldBe true
    }

    @Test
    @Tag("CORE-HID-6")
    fun `moving to the trash with its images takes only those in no other collection, undo brings all back hidden`() {
        val memes = api.createCollection(mark, "Memes")
        val skies = api.createCollection(mark, "Skies")
        val (only1, only2, shared, trashedBefore) = saveAll(mark, "o1", "o2", "shared", "trashed before")
        add(memes, only1, only2, shared, trashedBefore)
        add(skies, shared)
        api.post(mark, "/api/v1/items/trash", ids(trashedBefore))
        hide(memes)

        api.getJson(mark, "/api/v1/collections/$memes/trash-check").let {
            it["imageCount"].asLong() shouldBe 3
            it["imagesInNoOtherCollection"].asLong() shouldBe 2
        }

        clock.advance()
        api.mockDelete(mark, "/api/v1/collections/$memes?withImages=true").andExpect { status { isNoContent() } }
        // The two went at the same moment, so they are in the trash in the order of their ids.
        api.walkTrashedImages(mark).let {
            it.take(2) shouldContainExactlyInAnyOrder listOf(only1, only2)
            it.drop(2) shouldContainExactly listOf(trashedBefore)
        }
        library() shouldContainExactly listOf(shared)
        api.getJson(mark, "/api/v1/trash/collections")["items"][0].let {
            it["hidden"].asBoolean() shouldBe true
            it["imagesTrashedWithIt"].asLong() shouldBe 2
        }

        api
            .read(
                api.post(mark, "/api/v1/collections/$memes/restore?withImages=true", ""),
            )["hidden"]
            .asBoolean() shouldBe
            true
        api.walkTrashedImages(mark) shouldContainExactly listOf(trashedBefore)
        library() shouldContainExactly listOf(shared)
        api.walk(mark, "/api/v1/collections/$memes/items") shouldContainExactlyInAnyOrder listOf(shared, only2, only1)
    }

    @Test
    @Tag("CORE-HID-6")
    fun `without its images they go to Unsorted, and images restored on their own are hidden again`() {
        val memes = api.createCollection(mark, "Memes")
        val (a, b) = saveAll(mark, "a", "b")
        add(memes, a, b)
        hide(memes)
        api.post(mark, "/api/v1/items/trash", ids(b))
        clock.advance()

        api.mockDelete(mark, "/api/v1/collections/$memes")
        library() shouldContainExactly listOf(a)
        api.getJson(mark, "/api/v1/trash/collections")["items"][0]["imagesTrashedWithIt"].absent() shouldBe true

        api.read(api.post(mark, "/api/v1/collections/$memes/restore", ""))["hidden"].asBoolean() shouldBe true
        library() shouldContainExactly emptyList()
        api.post(mark, "/api/v1/items/restore", ids(b)).andExpect { status { isNoContent() } }
        library() shouldContainExactly emptyList()
        libraryCount() shouldBe 0
    }

    @Test
    @Tag("CORE-HID-1")
    fun `members reach only their own collections, and hiding is only the owner's library`() {
        val memes = api.createCollection(mark, "Memes")
        val (a) = saveAll(mark, "a", collectionId = memes)
        val (annas) = saveAll(anna, "anna's")

        hide(memes, user = anna).andExpect { status { isNotFound() } }
        show(memes, user = anna).andExpect { status { isNotFound() } }
        api.get(anna, "/api/v1/collections/$memes/trash-check").andExpect { status { isNotFound() } }
        api.mockDelete(anna, "/api/v1/collections/$memes?withImages=true").andExpect { status { isNotFound() } }
        api.getJson(mark, "/api/v1/collections/$memes")["hidden"].asBoolean() shouldBe false

        hide(memes)
        library() shouldContainExactly emptyList()
        library(anna) shouldContainExactly listOf(annas)
        library(mark).contains(a) shouldBe false
        hide(UUID.randomUUID()).andExpect { status { isNotFound() } }
    }
}
