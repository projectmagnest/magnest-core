package io.projectmagnest.core.content.adapter.inbound.rest

import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.projectmagnest.core.content.adapter.inbound.schedule.CompressionRunWorker
import io.projectmagnest.core.content.adapter.outbound.persistence.jooq.tables.references.IMAGE_ITEM
import io.projectmagnest.core.content.application.port.CompressionRunRepository
import io.projectmagnest.core.content.ids
import io.projectmagnest.core.storage.api.FileVariant
import io.projectmagnest.core.storage.api.StoredFileId
import io.projectmagnest.core.testing.ComponentTest
import io.projectmagnest.core.users.api.ImageSaveSettings
import io.projectmagnest.core.users.api.UserId
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import tools.jackson.databind.JsonNode
import java.time.Instant
import java.util.UUID

/** Compressing saved images, and how they are stored (CORE-IMG-3, 14, 16; CORE-COMP-1 to 5). */
@ComponentTest
class CompressionComponentTest : ContentComponentTestBase() {
    @Autowired private lateinit var worker: CompressionRunWorker

    @Autowired private lateinit var runs: CompressionRunRepository

    /** More than 1 MB, so that the item view suggests compressing it. */
    private val large = "L".repeat(1_200_000)

    private fun settings(
        user: UUID,
        maxSide: Int = 1024,
        quality: Int = 95,
        alwaysCompress: Boolean = false,
        lastCompressed: Boolean = true,
    ) {
        users.settings[UserId(user)] = ImageSaveSettings(lastCompressed, maxSide, quality, alwaysCompress)
    }

    private fun item(id: UUID): JsonNode = api.getJson(mark, "/api/v1/items/$id")

    private fun fileIdOf(id: UUID): UUID =
        dsl
            .select(IMAGE_ITEM.FILE_ID)
            .from(IMAGE_ITEM)
            .where(IMAGE_ITEM.ITEM_ID.eq(id))
            .fetchSingle()
            .value1()!!

    @Test
    @Tag("CORE-IMG-3")
    @Tag("CORE-IMG-14")
    @Tag("CORE-IMG-16")
    fun `the save options name the user's settings, the last choice and whether originals may be saved`() {
        settings(mark, maxSide = 1280, quality = 90, lastCompressed = false)
        api.get(mark, "/api/v1/images/save-options").andExpect {
            status { isOk() }
            jsonPath("$.limits.maxFileSize") { value(35_000_000) }
            jsonPath("$.compression.maxSide") { value(1280) }
            jsonPath("$.compression.quality") { value(90) }
            jsonPath("$.originalsAllowed") { value(true) }
            jsonPath("$.lastSaveMode") { value("original") }
            jsonPath("$.diskSpace.state") { value("ok") }
            jsonPath("$.diskSpace.freeBytes") { doesNotExist() }
        }

        settings(mark, alwaysCompress = true)
        api.get(mark, "/api/v1/images/save-options").andExpect {
            jsonPath("$.originalsAllowed") { value(false) }
            jsonPath("$.lastSaveMode") { value("compressed") }
        }
    }

    @Test
    @Tag("CORE-IMG-14")
    @Tag("CORE-COMP-1")
    fun `an image is compressed with the owner's settings and its details say so`() {
        settings(mark, maxSide = 1080, quality = 100)
        api.upload(mark, "photo", mode = "compressed").andExpect {
            jsonPath("$.item.width") { value(1080) }
            jsonPath("$.storedAs") { value("compressed") }
        }
        val id = api.getJson(mark, "/api/v1/library/items")["items"][0]["id"].asString()

        api.get(mark, "/api/v1/items/$id").andExpect {
            jsonPath("$.storage.storedAs") { value("compressed") }
            jsonPath("$.storage.maxSide") { value(1080) }
            jsonPath("$.storage.quality") { value(100) }
            jsonPath("$.storage.originalWidth") { value(4000) }
            jsonPath("$.storage.originalHeight") { value(3000) }
            jsonPath("$.storage.originalSize") { value(5) }
            jsonPath("$.storage.canCompress") { value(false) }
            jsonPath("$.storage.suggestCompress") { value(false) }
        }
    }

    @Test
    @Tag("CORE-IMG-16")
    fun `while originals are turned off an image sent as the original is compressed`() {
        settings(mark, alwaysCompress = true)

        api.upload(mark, "photo", mode = "original").andExpect {
            status { isCreated() }
            jsonPath("$.item.format") { value("webp") }
            jsonPath("$.storedAs") { value("compressed") }
        }
        api.upload(mark, "GIF89a moving", mode = "original").andExpect {
            jsonPath("$.item.format") { value("gif") }
            jsonPath("$.storedAs") { value("original") }
        }
    }

    @Test
    @Tag("CORE-COMP-1")
    @Tag("CORE-COMP-2")
    fun `a large original is suggested for compressing until the user keeps it`() {
        val id = api.save(mark, large)
        val small = api.save(mark, "small photo")
        val animated = api.save(mark, "GIF89a" + large)

        api.get(mark, "/api/v1/items/$id").andExpect {
            jsonPath("$.storage.storedAs") { value("original") }
            jsonPath("$.storage.maxSide") { doesNotExist() }
            jsonPath("$.storage.canCompress") { value(true) }
            jsonPath("$.storage.suggestCompress") { value(true) }
            jsonPath("$.storage.keepOriginal") { value(false) }
        }
        item(small)["storage"]["suggestCompress"].asBoolean() shouldBe false
        item(small)["storage"]["canCompress"].asBoolean() shouldBe true
        item(animated)["storage"]["suggestCompress"].asBoolean() shouldBe false
        item(animated)["storage"]["canCompress"].asBoolean() shouldBe false

        api.put(mark, "/api/v1/items/$id/keep-original", "").andExpect { status { isNoContent() } }

        api.get(mark, "/api/v1/items/$id").andExpect {
            jsonPath("$.storage.keepOriginal") { value(true) }
            jsonPath("$.storage.suggestCompress") { value(false) }
            jsonPath("$.storage.canCompress") { value(true) }
        }
        api.put(anna, "/api/v1/items/$id/keep-original", "").andExpect {
            status { isNotFound() }
            jsonPath("$.code") { value("content.item-not-found") }
        }
    }

    @Test
    @Tag("CORE-COMP-3")
    @Tag("CORE-COMP-5")
    fun `compressing one image changes only its file, frees the original and still recognizes it as a duplicate`() {
        val skies = api.createCollection(mark, "Night skies")
        val id = api.save(mark, large, skies)
        api.put(mark, "/api/v1/items/$id/details", """{"title":"Moon","description":"Big"}""")
        val original = fileIdOf(id)
        val before = item(id)

        api.post(mark, "/api/v1/items/$id/compression", "").andExpect {
            status { isOk() }
            jsonPath("$.freedBytes") { value(1_200_000 - 120_013) }
            jsonPath("$.item.storage.storedAs") { value("compressed") }
            jsonPath("$.item.storage.originalSize") { value(1_200_000) }
            jsonPath("$.item.image.format") { value("webp") }
            jsonPath("$.item.image.title") { value("Moon") }
            jsonPath("$.item.description") { value("Big") }
            jsonPath("$.item.collections[0].name") { value("Night skies") }
            jsonPath("$.item.image.savedAt") { value(before["image"]["savedAt"].asString()) }
        }

        storage.open(StoredFileId(original), FileVariant.STORED).shouldBeNull()
        storage.open(StoredFileId(fileIdOf(id)), FileVariant.STORED).shouldNotBeNull()
        api.upload(mark, large).andExpect { jsonPath("$.duplicateOf.itemId") { value(id.toString()) } }
        api.post(mark, "/api/v1/items/$id/compression", "").andExpect {
            status { isConflict() }
            jsonPath("$.code") { value("content.image-already-compressed") }
        }
    }

    @Test
    @Tag("CORE-COMP-3")
    fun `a file another image still uses is not freed, and the other image keeps its original`() {
        val first = api.save(mark, large)
        val copy =
            api
                .upload(
                    mark,
                    large,
                    duplicates = "save",
                ).let { UUID.fromString(api.read(it)["item"]["id"].asString()) }
        val shared = fileIdOf(first)
        fileIdOf(copy) shouldBe shared

        api.post(mark, "/api/v1/items/compression-estimate", ids(first)).andExpect {
            jsonPath("$.toCompress") { value(1) }
            jsonPath("$.sharedFiles") { value(1) }
            jsonPath("$.estimatedFreedBytes") { value(0) }
        }
        api.post(mark, "/api/v1/items/$first/compression", "").andExpect { jsonPath("$.freedBytes") { value(0) } }

        storage.open(StoredFileId(shared), FileVariant.STORED).shouldNotBeNull()
        item(copy)["storage"]["storedAs"].asString() shouldBe "original"

        api.post(mark, "/api/v1/items/$copy/compression", "").andExpect {
            jsonPath("$.freedBytes") { value(1_200_000 - 120_013) }
        }
        fileIdOf(copy) shouldBe fileIdOf(first) // the same compressed bytes are stored once
        storage.open(StoredFileId(shared), FileVariant.STORED).shouldBeNull()
    }

    @Test
    @Tag("CORE-COMP-3")
    fun `animated images, files that would not get smaller and other users' images are refused`() {
        val animated = api.save(mark, "GIF89a moving")
        val stubborn = api.save(mark, storage.notSmaller + large)

        api.post(mark, "/api/v1/items/$animated/compression", "").andExpect {
            status { isConflict() }
            jsonPath("$.code") { value("content.image-animated") }
        }
        api.post(mark, "/api/v1/items/$stubborn/compression", "").andExpect {
            status { isConflict() }
            jsonPath("$.code") { value("content.compression-not-smaller") }
        }
        api.get(mark, "/api/v1/items/$stubborn").andExpect {
            jsonPath("$.storage.storedAs") { value("original") }
            jsonPath("$.storage.keepOriginal") { value(true) }
            jsonPath("$.storage.suggestCompress") { value(false) }
        }
        api.post(anna, "/api/v1/items/$stubborn/compression", "").andExpect { status { isNotFound() } }
    }

    @Test
    @Tag("CORE-COMP-4")
    fun `the estimate counts originals, skipped images and the space it frees with the user's settings`() {
        settings(mark, maxSide = 1280, quality = 90)
        val originals = listOf(api.save(mark, large), api.save(mark, "small one"))
        val compressed =
            api.upload(mark, "packed", mode = "compressed").let {
                UUID.fromString(api.read(it)["item"]["id"].asString())
            }
        val animated = api.save(mark, "GIF89a moving")
        val annas = api.save(anna, "anna's")

        api
            .post(
                mark,
                "/api/v1/items/compression-estimate",
                ids(*(originals + compressed + animated + annas).toTypedArray()),
            ).andExpect {
                status { isOk() }
                jsonPath("$.toCompress") { value(2) }
                jsonPath("$.alreadyCompressed") { value(1) }
                jsonPath("$.animated") { value(1) }
                jsonPath("$.sharedFiles") { value(0) }
                // 1280 × 960 / 4 bytes estimated; the small file would not free anything.
                jsonPath("$.estimatedFreedBytes") { value(1_200_000 - 307_200) }
                jsonPath("$.compression.maxSide") { value(1280) }
                jsonPath("$.compression.quality") { value(90) }
            }
    }

    @Test
    @Tag("CORE-COMP-4")
    fun `several images are compressed in the background with a summary at the end`() {
        val big = api.save(mark, large)
        val small = api.save(mark, "small photo")
        val compressed =
            api.upload(mark, "packed", mode = "compressed").let {
                UUID.fromString(api.read(it)["item"]["id"].asString())
            }
        val animated = api.save(mark, "GIF89a moving")
        val stubborn = api.save(mark, storage.notSmaller + "x")
        val broken = api.save(mark, storage.brokenOnCompress + "x")
        val annas = api.save(anna, "anna's")

        val run =
            api.read(
                api
                    .post(
                        mark,
                        "/api/v1/compression-runs",
                        ids(big, small, compressed, animated, stubborn, broken, annas),
                    ).andExpect {
                        status { isAccepted() }
                    },
            )
        val runId = run["id"].asString()
        val summary = waitForEnd(runId)

        summary["total"].asInt() shouldBe 6
        summary["compressed"].asInt() shouldBe 2
        summary["skipped"].asInt() shouldBe 3
        summary["failed"].asInt() shouldBe 1
        // The small file's compressed version is larger in the fake: it frees nothing.
        summary["freedBytes"].asLong() shouldBe 1_200_000L - 120_013
        item(big)["storage"]["storedAs"].asString() shouldBe "compressed"
        item(small)["storage"]["storedAs"].asString() shouldBe "compressed"
        item(broken)["storage"]["storedAs"].asString() shouldBe "original"
        api.getJson(anna, "/api/v1/items/$annas")["storage"]["storedAs"].asString() shouldBe "original"

        api.getJson(mark, "/api/v1/compression-runs")["items"][0]["id"].asString() shouldBe runId
        api.post(mark, "/api/v1/compression-runs/$runId/seen", "").andExpect { status { isNoContent() } }
        api.getJson(mark, "/api/v1/compression-runs")["items"].size() shouldBe 0
        api.get(anna, "/api/v1/compression-runs/$runId").andExpect {
            status { isNotFound() }
            jsonPath("$.code") { value("content.compression-run-not-found") }
        }
    }

    @Test
    @Tag("CORE-COMP-4")
    fun `a run interrupted by a restart goes on with the images left`() {
        val done = api.save(mark, "first")
        val left = api.save(mark, large)
        val runId = UUID.randomUUID()
        runs.create(runId, mark, Instant.parse("2026-12-01T09:00:00Z"), listOf(done, left))
        runs.record(runId, done, io.projectmagnest.core.content.domain.RunItemState.SKIPPED, 0)

        worker.afterStart()

        val summary = waitForEnd(runId.toString())
        summary["skipped"].asInt() shouldBe 1
        summary["compressed"].asInt() shouldBe 1
        item(done)["storage"]["storedAs"].asString() shouldBe "original"
        item(left)["storage"]["storedAs"].asString() shouldBe "compressed"
    }

    @Test
    @Tag("CORE-COMP-1")
    fun `images saved before compression was recorded get their details after the start`() {
        val original = api.save(mark, "old original")
        val compressed =
            api.upload(mark, "old packed", mode = "compressed").let {
                UUID.fromString(api.read(it)["item"]["id"].asString())
            }
        dsl.execute(
            "UPDATE content.image_item SET stored_as = NULL, compress_max_side = NULL, compress_quality = NULL, " +
                "original_width = NULL, original_height = NULL, original_size = NULL",
        )

        worker.afterStart()

        item(original)["storage"]["storedAs"].asString() shouldBe "original"
        api.get(mark, "/api/v1/items/$compressed").andExpect {
            jsonPath("$.storage.storedAs") { value("compressed") }
            jsonPath("$.storage.maxSide") { value(2560) }
            jsonPath("$.storage.quality") { value(90) }
            jsonPath("$.storage.originalSize") { doesNotExist() }
        }
    }

    private fun waitForEnd(runId: String): JsonNode {
        repeat(WAIT_STEPS) {
            val run = api.getJson(mark, "/api/v1/compression-runs/$runId")
            if (run["state"].asString() == "finished") return run
            Thread.sleep(WAIT_MILLIS)
        }
        error("Run $runId did not finish")
    }

    private companion object {
        const val WAIT_STEPS = 100
        const val WAIT_MILLIS = 50L
    }
}
