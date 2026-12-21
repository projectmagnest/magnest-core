package io.projectmagnest.core.content.adapter.inbound.rest

import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.projectmagnest.core.content.adapter.outbound.persistence.JooqUploadRequestRepository
import io.projectmagnest.core.content.application.port.UploadClaim
import io.projectmagnest.core.content.application.usecase.PurgeContentUseCase
import io.projectmagnest.core.content.ids
import io.projectmagnest.core.testing.ComponentTest
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import java.time.Duration
import java.util.UUID

/** What the browser extension sends with an image, repeated requests and the "Save to" list (EXT-IMG, EXT-QUEUE). */
@ComponentTest
class ExtensionUploadComponentTest : ContentComponentTestBase() {
    @Autowired private lateinit var requests: JooqUploadRequestRepository

    @Autowired private lateinit var purge: PurgeContentUseCase

    @Test
    @Tag("EXT-IMG-1")
    @Tag("EXT-IMG-5")
    @Tag("CORE-ITEM-5")
    fun `the page address and the screenshot flag show in the item's details`() {
        // given
        val id =
            api
                .read(api.upload(mark, "shot", sourceUrl = "https://example.org/page", screenshot = true))["item"]["id"]
                .asString()
        val plain = api.save(mark, "photo")

        // then
        api.get(mark, "/api/v1/items/$id").andExpect {
            jsonPath("$.sourceUrl") { value("https://example.org/page") }
            jsonPath("$.screenshot") { value(true) }
        }
        api.get(mark, "/api/v1/items/$plain").andExpect {
            jsonPath("$.sourceUrl") { doesNotExist() }
            jsonPath("$.screenshot") { value(false) }
        }
    }

    @Test
    @Tag("EXT-IMG-1")
    fun `a page address that is not http or https is refused and nothing is saved`() {
        api.upload(mark, "photo", sourceUrl = "javascript:alert(1)").andExpect {
            status { isBadRequest() }
            jsonPath("$.code") { value("content.source-url-invalid") }
        }
        storage.stored.size shouldBe 0
    }

    @Test
    @Tag("EXT-QUEUE-3")
    fun `a repeated request with the same key saves once and gets the same answer, even after the trash`() {
        // given
        val key = UUID.randomUUID().toString()
        val first = api.read(api.upload(mark, "photo", idempotencyKey = key))["item"]["id"].asString()

        // when
        api.upload(mark, "photo", idempotencyKey = key).andExpect {
            status { isCreated() }
            header { string("Idempotent-Replayed", "true") }
            jsonPath("$.item.id") { value(first) }
        }
        api.post(mark, "/api/v1/items/trash", ids(UUID.fromString(first))).andExpect { status { isNoContent() } }
        api.upload(mark, "photo", idempotencyKey = key).andExpect {
            status { isCreated() }
            jsonPath("$.item.id") { value(first) }
        }

        // then
        storage.stored.size shouldBe 1
        api.getJson(mark, "/api/v1/library/items")["items"].size() shouldBe 0
    }

    @Test
    @Tag("EXT-QUEUE-3")
    fun `keys belong to one user, and another key saves again`() {
        val key = UUID.randomUUID().toString()
        api.upload(mark, "photo", idempotencyKey = key).andExpect { status { isCreated() } }
        api.upload(anna, "photo", idempotencyKey = key).andExpect {
            status { isCreated() }
            header { doesNotExist("Idempotent-Replayed") }
        }
        api.upload(mark, "photo", duplicates = "save", idempotencyKey = UUID.randomUUID().toString()).andExpect {
            header { doesNotExist("Idempotent-Replayed") }
        }
        api.getJson(mark, "/api/v1/library/items")["items"].size() shouldBe 2
        api.getJson(anna, "/api/v1/library/items")["items"].size() shouldBe 1
    }

    @Test
    @Tag("EXT-QUEUE-3")
    @Tag("CORE-IMG-7")
    fun `a held-back duplicate is not kept under the key, so Save anyway works with it`() {
        // given
        api.save(mark, "photo")
        val key = UUID.randomUUID().toString()

        // when
        api.upload(mark, "photo", idempotencyKey = key).andExpect {
            status { isOk() }
            jsonPath("$.duplicateOf") { exists() }
        }

        // then
        api.upload(mark, "photo", duplicates = "save", idempotencyKey = key).andExpect {
            status { isCreated() }
            header { doesNotExist("Idempotent-Replayed") }
        }
    }

    @Test
    @Tag("EXT-QUEUE-3")
    fun `a key that is not a UUID is refused`() {
        api.upload(mark, "photo", idempotencyKey = "not-a-uuid").andExpect {
            status { isBadRequest() }
            jsonPath("$.code") { value("content.idempotency-key-invalid") }
        }
    }

    @Test
    @Tag("EXT-QUEUE-3")
    fun `a pending key is held by one request at a time, and one left by a dead request is taken over once`() {
        // given
        val key = UUID.randomUUID()
        val now = clock.instant()
        requests.claim(mark, key, now, now.minusSeconds(600)) shouldBe UploadClaim.Claimed

        // then
        requests.claim(mark, key, now, now.minusSeconds(600)) shouldBe UploadClaim.Pending
        val later = now.plus(Duration.ofMinutes(11))
        requests.claim(mark, key, later, later.minusSeconds(600)) shouldBe UploadClaim.Claimed
        requests.claim(mark, key, later, later.minusSeconds(600)) shouldBe UploadClaim.Pending
    }

    @Test
    @Tag("EXT-QUEUE-3")
    fun `keys are forgotten after 90 days`() {
        // given
        val key = UUID.randomUUID().toString()
        api.upload(mark, "photo", idempotencyKey = key)

        // when
        clock.advance(Duration.ofDays(91))
        purge.forgetOldUploadKeys() shouldBe 1

        // then
        api.upload(mark, "photo", duplicates = "save", idempotencyKey = key).andExpect {
            header { doesNotExist("Idempotent-Replayed") }
        }
    }

    @Test
    @Tag("EXT-IMG-2")
    fun `the Save to list has every collection outside the trash, newest activity first`() {
        // given
        val older = api.createCollection(mark, "Older")
        clock.advance()
        val newer = api.createCollection(mark, "Newer")
        clock.advance()
        val trashed = api.createCollection(mark, "Trashed")
        api.mockDelete(mark, "/api/v1/collections/$trashed").andExpect { status { isNoContent() } }
        api.createCollection(anna, "Anna's")
        clock.advance()
        api.save(mark, "photo", older)

        // then
        val names = api.getJson(mark, "/api/v1/collection-names")
        (0 until names.size()).map { names[it]["id"].asString() } shouldContainExactly
            listOf(older.toString(), newer.toString())
        (0 until names.size()).map { names[it]["name"].asString() } shouldContainExactly listOf("Older", "Newer")
    }
}
