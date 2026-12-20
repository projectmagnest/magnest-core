package io.projectmagnest.core.content.adapter.inbound.rest

import io.kotest.matchers.shouldBe
import io.projectmagnest.core.content.ids
import io.projectmagnest.core.storage.api.DiskState
import io.projectmagnest.core.storage.api.DiskStatus
import io.projectmagnest.core.testing.ComponentTest
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test

@ComponentTest
class DiskSpaceComponentTest : ContentComponentTestBase() {
    @Test
    @Tag("CORE-IMG-11")
    fun `every signed-in user learns that space is low, only admins how much is left`() {
        storage.disk = DiskStatus(DiskState.LOW, 8_400_000_000, 2_000_000_000_000)

        api.get(mark, "/api/v1/images/disk-space").andExpect {
            status { isOk() }
            jsonPath("$.state") { value("low") }
            jsonPath("$.freeBytes") { doesNotExist() }
            jsonPath("$.totalBytes") { doesNotExist() }
        }
        api.get(anna, "/api/v1/images/disk-space", admin = true).andExpect {
            status { isOk() }
            jsonPath("$.state") { value("low") }
            jsonPath("$.freeBytes") { value(8_400_000_000) }
            jsonPath("$.totalBytes") { value(2_000_000_000_000) }
        }
    }

    @Test
    @Tag("CORE-IMG-11")
    fun `the warning goes away by itself when there is enough space again`() {
        storage.disk = DiskStatus(DiskState.LOW, 8_400_000_000, 2_000_000_000_000)
        api.getJson(mark, "/api/v1/images/disk-space")["state"].asString() shouldBe "low"

        storage.disk = DiskStatus(DiskState.OK, 80_000_000_000, 2_000_000_000_000)

        api.getJson(mark, "/api/v1/images/disk-space")["state"].asString() shouldBe "ok"
    }

    @Test
    @Tag("CORE-IMG-12")
    fun `a full disk refuses new images, while browsing and moving to the trash still work`() {
        val saved = saveAll(mark, "photo-1", "photo-2")
        storage.disk = DiskStatus(DiskState.FULL, 400_000_000, 2_000_000_000_000)

        api.getJson(mark, "/api/v1/images/disk-space")["state"].asString() shouldBe "full"
        api.upload(mark, "photo-3").andExpect {
            status { isConflict() }
            jsonPath("$.code") { value("storage.disk-full") }
        }
        api.get(mark, "/api/v1/library/items").andExpect {
            status { isOk() }
            jsonPath("$.items.length()") { value(2) }
        }
        api.post(mark, "/api/v1/items/trash", ids(saved.first())).andExpect { status { isNoContent() } }
        api.getJson(mark, "/api/v1/library/counts")["images"].asLong() shouldBe 1
    }
}
