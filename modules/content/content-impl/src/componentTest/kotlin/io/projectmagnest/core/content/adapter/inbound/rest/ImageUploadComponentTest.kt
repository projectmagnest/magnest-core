package io.projectmagnest.core.content.adapter.inbound.rest

import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.projectmagnest.core.content.idList
import io.projectmagnest.core.testing.ComponentTest
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import java.util.UUID

@ComponentTest
class ImageUploadComponentTest : ContentComponentTestBase() {
    @Test
    @Tag("CORE-IMG-4")
    @Tag("CORE-IMG-5")
    fun `the limits for one image are answered to a signed-in user for the save popup`() {
        api.get(mark, "/api/v1/images/limits").andExpect {
            status { isOk() }
            jsonPath("$.maxFileSize") { value(35_000_000) }
            jsonPath("$.maxPixels") { value(100_000_000) }
        }
    }

    @Test
    @Tag("CORE-IMG-1")
    @Tag("CORE-IMG-10")
    fun `a saved image is answered with what the grid needs and appears in the library at once`() {
        api.upload(mark, "photo", fileName = "C:\\Users\\mark\\Holiday\u0007 beach.jpg").andExpect {
            status { isCreated() }
            jsonPath("$.item.width") { value(4000) }
            jsonPath("$.item.height") { value(3000) }
            jsonPath("$.item.format") { value("jpeg") }
            jsonPath("$.item.animated") { value(false) }
            jsonPath("$.item.savedAt") { value("2026-12-01T10:00:00Z") }
            jsonPath("$.duplicateOf") { doesNotExist() }
        }
        val id = api.getJson(mark, "/api/v1/library/items")["items"].idList().single()
        api.get(mark, "/api/v1/items/$id").andExpect {
            jsonPath("$.fileName") { value("Holiday beach.jpg") }
            jsonPath("$.size") { value(5) }
        }
    }

    @Test
    @Tag("CORE-IMG-10")
    fun `a file name longer than 255 characters is refused`() {
        api.upload(mark, "photo", fileName = "a".repeat(256)).andExpect {
            status { isBadRequest() }
            jsonPath("$.code") { value("content.file-name-invalid") }
        }
        storage.stored.size shouldBe 0
    }

    @Test
    @Tag("CORE-IMG-2")
    fun `an image goes into the chosen collection, or into Unsorted without one`() {
        val skies = api.createCollection(mark, "Night skies")
        val inCollection = api.save(mark, "moon", skies)
        val unsorted = api.save(mark, "sun")

        api.getJson(mark, "/api/v1/collections/$skies/items")["items"].idList() shouldContainExactly
            listOf(inCollection)
        api.getJson(mark, "/api/v1/library/unsorted/items")["items"].idList() shouldContainExactly listOf(unsorted)
    }

    @Test
    @Tag("CORE-IMG-2")
    fun `a collection that is not the user's is answered as not found and nothing is saved`() {
        val annas = api.createCollection(anna, "Anna's")
        api.upload(mark, "photo", collectionId = annas).andExpect {
            status { isNotFound() }
            jsonPath("$.code") { value("content.collection-not-found") }
        }
        api.upload(mark, "photo", collectionId = UUID.randomUUID()).andExpect { status { isNotFound() } }
        storage.stored.size shouldBe 0
    }

    @Test
    @Tag("CORE-IMG-3")
    fun `compressed images are stored as WebP, animated ones as they are`() {
        api.upload(mark, "photo", mode = "compressed").andExpect {
            status { isCreated() }
            jsonPath("$.item.format") { value("webp") }
            jsonPath("$.item.width") { value(1024) }
            jsonPath("$.storedAs") { value("compressed") }
        }
        api.upload(mark, "GIF89a", mode = "compressed").andExpect {
            jsonPath("$.item.format") { value("gif") }
            jsonPath("$.item.animated") { value(true) }
            jsonPath("$.item.animatedPreview") { value(true) }
        }
    }

    @ParameterizedTest
    @CsvSource(
        "UNSUPPORTED, storage.image-unsupported",
        "HEIC, storage.image-heic",
        "TOO_LARGE, storage.image-too-large",
        "TOO_MANY_PIXELS, storage.image-too-many-pixels",
        "UNREADABLE, storage.image-unreadable",
    )
    @Tag("CORE-IMG-4")
    @Tag("CORE-IMG-5")
    fun `a file storage refuses is answered with storage's reason and nothing is saved`(
        reason: String,
        code: String,
    ) {
        api.upload(mark, "reject:$reason").andExpect {
            status { isUnprocessableContent() }
            jsonPath("$.code") { value(code) }
        }
        api.getJson(mark, "/api/v1/library/counts")["images"].asLong() shouldBe 0
    }

    @Test
    @Tag("CORE-IMG-7")
    fun `a file the user already has is held back and named, and saved anyway on request`() {
        val first = api.save(mark, "photo")
        clock.advance()

        api.upload(mark, "photo").andExpect {
            status { isOk() }
            jsonPath("$.duplicateOf.itemId") { value(first.toString()) }
            jsonPath("$.duplicateOf.savedAt") { value("2026-12-01T10:00:00Z") }
            jsonPath("$.item") { doesNotExist() }
        }
        storage.receivedCount() shouldBe 0

        api.upload(mark, "photo", duplicates = "save").andExpect { status { isCreated() } }
        api.getJson(mark, "/api/v1/library/counts")["images"].asLong() shouldBe 2
        storage.stored.size shouldBe 1
    }

    @Test
    @Tag("CORE-IMG-7")
    fun `the same image saved compressed is still recognised by its original bytes`() {
        val first = api.read(api.upload(mark, "photo", mode = "compressed"))["item"]["id"].asString()
        api.upload(mark, "photo").andExpect { jsonPath("$.duplicateOf.itemId") { value(first) } }
    }

    @Test
    @Tag("CORE-IMG-7")
    fun `only the user's own library outside the trash counts as a duplicate`() {
        val annas = api.save(anna, "photo")
        api.upload(mark, "photo").andExpect { status { isCreated() } }

        api.post(anna, "/api/v1/items/trash", """{"itemIds":["$annas"]}""").andExpect { status { isNoContent() } }
        api.upload(anna, "photo").andExpect { status { isCreated() } }
    }
}
