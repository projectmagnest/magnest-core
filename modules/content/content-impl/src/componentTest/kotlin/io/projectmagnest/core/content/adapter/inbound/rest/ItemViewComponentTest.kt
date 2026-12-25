package io.projectmagnest.core.content.adapter.inbound.rest

import io.kotest.matchers.shouldBe
import io.projectmagnest.core.content.elementsList
import io.projectmagnest.core.content.ids
import io.projectmagnest.core.testing.ComponentTest
import org.hamcrest.Matchers.startsWith
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import java.util.UUID

@ComponentTest
class ItemViewComponentTest : ContentComponentTestBase() {
    private fun neighbours(
        id: UUID,
        query: String,
    ): Pair<String?, String?> {
        val item = api.getJson(mark, "/api/v1/items/$id?$query")
        return item["previousId"]?.takeUnless { it.isNull }?.asString() to
            item["nextId"]?.takeUnless { it.isNull }?.asString()
    }

    @Test
    @Tag("CORE-ITEM-1")
    fun `an image that does not exist, is in the trash or is someone else's is not found, all alike`() {
        val annas = api.save(anna, "x")
        val (trashed) = saveAll(mark, "t")
        api.post(mark, "/api/v1/items/trash", ids(trashed))

        listOf(annas, trashed, UUID.randomUUID()).forEach { id ->
            api.get(mark, "/api/v1/items/$id").andExpect {
                status { isNotFound() }
                jsonPath("$.code") { value("content.item-not-found") }
            }
            api.get(mark, "/api/v1/items/$id/file").andExpect { status { isNotFound() } }
            api.get(mark, "/api/v1/items/$id/preview/small").andExpect { status { isNotFound() } }
            api.get(mark, "/api/v1/items/$id/download").andExpect { status { isNotFound() } }
        }
    }

    @Test
    @Tag("CORE-ITEM-1")
    @Tag("CORE-IMG-8")
    @Tag("CORE-IMG-9")
    fun `the stored file and its previews are sent to the owner, cached and never run as anything else`() {
        val (photo, gif) = saveAll(mark, "photo", "GIF89a")

        api.get(mark, "/api/v1/items/$photo/file").andExpect {
            status { isOk() }
            content { contentType("image/jpeg") }
            content { string("photo") }
            header { string("Cache-Control", "max-age=31536000, private, immutable") }
            header { string("X-Content-Type-Options", "nosniff") }
            header { string("Content-Security-Policy", "default-src 'none'") }
        }
        api.get(mark, "/api/v1/items/$photo/preview/medium").andExpect {
            content { contentType("image/webp") }
            content { string("medium-preview") }
        }
        api.get(mark, "/api/v1/items/$photo/preview/animated").andExpect {
            status { isNotFound() }
            jsonPath("$.code") { value("content.preview-not-found") }
        }
        api.get(mark, "/api/v1/items/$gif/preview/animated").andExpect { content { string("animated-preview") } }
    }

    @Test
    @Tag("CORE-ITEM-2")
    fun `previous and next follow the order of the grid the image was opened from`() {
        val skies = api.createCollection(mark, "Skies")
        val (a, b, c, d) = saveAll(mark, "a", "b", "c", "d")
        listOf(d, a, c).forEach { id ->
            clock.advance()
            api.post(mark, "/api/v1/collections/$skies/items", """{"items":[{"itemId":"$id"}]}""")
        }

        neighbours(b, "in=library") shouldBe ("$c" to "$a")
        neighbours(d, "in=library") shouldBe (null to "$c")
        neighbours(a, "in=library") shouldBe ("$b" to null)
        neighbours(b, "in=unsorted") shouldBe (null to null)
        neighbours(c, "in=collection&collectionId=$skies") shouldBe (null to "$a")
        neighbours(a, "in=collection&collectionId=$skies") shouldBe ("$c" to "$d")
        neighbours(d, "in=collection&collectionId=$skies") shouldBe ("$a" to null)
        neighbours(b, "in=collection&collectionId=$skies") shouldBe (null to null)
        neighbours(b, "") shouldBe (null to null)
        api.get(mark, "/api/v1/items/$b?in=collection").andExpect { status { isNotFound() } }
        api.get(anna, "/api/v1/items/$b?in=library").andExpect { status { isNotFound() } }
    }

    @Test
    @Tag("MOB-LIB-7")
    fun `the item view says where the image is in its grid and how many the grid holds`() {
        // given
        val skies = api.createCollection(mark, "Skies")
        val (a, b, c, d) = saveAll(mark, "a", "b", "c", "d")
        listOf(d, a).forEach { id ->
            clock.advance()
            api.post(mark, "/api/v1/collections/$skies/items", """{"items":[{"itemId":"$id"}]}""")
        }
        saveAll(anna, "someone else's")

        // then
        place(d, "in=library") shouldBe (1L to 4L)
        place(b, "in=library") shouldBe (3L to 4L)
        place(a, "in=library") shouldBe (4L to 4L)
        place(a, "in=collection&collectionId=$skies") shouldBe (1L to 2L)
        place(d, "in=collection&collectionId=$skies") shouldBe (2L to 2L)
        place(c, "in=unsorted") shouldBe (1L to 2L)
        place(b, "in=unsorted") shouldBe (2L to 2L)
        place(a, "in=unsorted") shouldBe (null to null)
        place(c, "in=collection&collectionId=$skies") shouldBe (null to null)
        place(c, "") shouldBe (null to null)

        // when one goes to the trash, the others move up
        api.post(mark, "/api/v1/items/trash", ids(d)).andExpect { status { isNoContent() } }

        // then
        place(b, "in=library") shouldBe (2L to 3L)
        place(a, "in=collection&collectionId=$skies") shouldBe (1L to 1L)
    }

    private fun place(
        id: UUID,
        query: String,
    ): Pair<Long?, Long?> {
        val body = api.read(api.get(mark, "/api/v1/items/$id?$query").andExpect { status { isOk() } })

        fun value(name: String) = body[name]?.takeUnless { it.isNull }?.asLong()
        return value("position") to value("count")
    }

    @Test
    @Tag("CORE-ITEM-2")
    fun `in Unsorted the neighbours are the other unsorted images`() {
        val skies = api.createCollection(mark, "Skies")
        val (a) = saveAll(mark, "a")
        saveAll(mark, "b", collectionId = skies)
        val (c) = saveAll(mark, "c")

        neighbours(c, "in=unsorted") shouldBe (null to "$a")
        neighbours(a, "in=unsorted") shouldBe ("$c" to null)
    }

    @Test
    @Tag("CORE-ITEM-3")
    fun `title and description are optional, trimmed and limited`() {
        val (photo) = saveAll(mark, "photo")
        api.put(mark, "/api/v1/items/$photo/details", """{"title":" Moon ","description":"Over the bay"}""").andExpect {
            status { isOk() }
            jsonPath("$.image.title") { value("Moon") }
            jsonPath("$.description") { value("Over the bay") }
        }
        api.put(mark, "/api/v1/items/$photo/details", """{"title":"   ","description":null}""").andExpect {
            jsonPath("$.image.title") { doesNotExist() }
            jsonPath("$.description") { doesNotExist() }
        }
        api
            .put(
                mark,
                "/api/v1/items/$photo/details",
                """{"title":"${"t".repeat(200)}","description":"${"d".repeat(2000)}"}""",
            ).andExpect { status { isOk() } }
        api.put(mark, "/api/v1/items/$photo/details", """{"title":"${"t".repeat(201)}"}""").andExpect {
            status { isUnprocessableContent() }
            jsonPath("$.code") { value("content.title-invalid") }
        }
        api.put(mark, "/api/v1/items/$photo/details", """{"description":"${"d".repeat(2001)}"}""").andExpect {
            jsonPath("$.code") { value("content.description-invalid") }
        }
        api.put(anna, "/api/v1/items/$photo/details", """{"title":"Mine"}""").andExpect { status { isNotFound() } }
    }

    @Test
    @Tag("CORE-ITEM-4")
    @Tag("CORE-ITEM-5")
    fun `the item view lists the image's collections by name and the facts of the stored file`() {
        val skies = api.createCollection(mark, "skies")
        val moons = api.createCollection(mark, "Moons")
        val (photo) = saveAll(mark, "photo", collectionId = skies)
        api.post(mark, "/api/v1/collections/$moons/items", """{"items":[{"itemId":"$photo"}]}""")

        val item = api.getJson(mark, "/api/v1/items/$photo")
        item["collections"].elementsList().map { it["name"].asString() } shouldBe listOf("Moons", "skies")
        item["image"]["width"].asInt() shouldBe 4000
        item["image"]["format"].asString() shouldBe "jpeg"
        item["size"].asLong() shouldBe 5
        item["image"]["savedAt"].asString() shouldBe "2026-12-01T10:00:01Z"
    }

    @Test
    @Tag("CORE-ITEM-6")
    fun `downloads are named after the title, else the uploaded name, else the date, and converted on request`() {
        val (photo) = saveAll(mark, "photo")
        clock.advance()
        val named = api.read(api.upload(mark, "named", fileName = "IMG_0001.JPG"))["item"]["id"].asString()

        api.get(mark, "/api/v1/items/$photo/download").andExpect {
            status { isOk() }
            content { string("photo") }
            header {
                string(
                    "Content-Disposition",
                    startsWith("attachment; filename=\"Image 2026-12-01 10.00.01.jpg\";"),
                )
            }
        }
        api.get(mark, "/api/v1/items/$named/download?format=png").andExpect {
            content { contentType("image/png") }
            content { string("converted-png") }
            header { string("Content-Disposition", startsWith("attachment; filename=\"IMG_0001.png\";")) }
        }
        api.put(mark, "/api/v1/items/$named/details", """{"title":"Moon: over/the bay"}""")
        api.get(mark, "/api/v1/items/$named/download?format=jpeg").andExpect {
            content { contentType("image/jpeg") }
            header { string("Content-Disposition", startsWith("attachment; filename=\"Moon_ over_the bay.jpg\";")) }
        }
    }

    @Test
    @Tag("CORE-ITEM-7")
    fun `an image moved to the trash disappears from the library and every collection`() {
        val skies = api.createCollection(mark, "Skies")
        val (photo) = saveAll(mark, "photo", collectionId = skies)
        api.post(mark, "/api/v1/items/collection-count", ids(photo)).andExpect { jsonPath("$.count") { value(1) } }

        api.post(mark, "/api/v1/items/trash", ids(photo)).andExpect { status { isNoContent() } }

        api.get(mark, "/api/v1/items/$photo").andExpect { status { isNotFound() } }
        api.getJson(mark, "/api/v1/collections/$skies")["imageCount"].asLong() shouldBe 0
        api.getJson(mark, "/api/v1/collections/$skies")["newestImages"].size() shouldBe 0
    }

    @Test
    @Tag("CORE-ITEM-7")
    @Tag("CORE-TRASH-1")
    fun `undo brings images back to the library and their collections, only the owner's`() {
        val skies = api.createCollection(mark, "Skies")
        val (a, b) = saveAll(mark, "a", "b", collectionId = skies)
        val (annas) = saveAll(anna, "x")
        api.post(mark, "/api/v1/items/trash", ids(a, b))
        api.post(anna, "/api/v1/items/trash", ids(annas))

        api.post(mark, "/api/v1/items/restore", ids(a, b, annas)).andExpect { status { isNoContent() } }

        api.walk(mark, "/api/v1/library/items") shouldBe listOf(b, a)
        api.walk(mark, "/api/v1/collections/$skies/items") shouldBe listOf(b, a)
        api.getJson(anna, "/api/v1/library/counts")["images"].asLong() shouldBe 0
    }
}
