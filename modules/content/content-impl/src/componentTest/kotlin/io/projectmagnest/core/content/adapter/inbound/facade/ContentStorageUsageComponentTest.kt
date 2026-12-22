package io.projectmagnest.core.content.adapter.inbound.facade

import io.kotest.matchers.shouldBe
import io.projectmagnest.core.content.adapter.inbound.rest.ContentComponentTestBase
import io.projectmagnest.core.content.ids
import io.projectmagnest.core.testing.ComponentTest
import io.projectmagnest.core.users.api.StorageUsage
import io.projectmagnest.core.users.api.UserId
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import java.util.UUID

@ComponentTest
@Tag("CORE-IMG-13")
class ContentStorageUsageComponentTest : ContentComponentTestBase() {
    @Autowired private lateinit var usage: StorageUsage

    @Test
    fun `the real size of every file a user saved, a file in several of their items once`() {
        // 7 and 9 bytes; the second "seven-b" is the same file saved anyway (duplicates=save).
        saveAll(mark, "seven-b", "nine-byte")
        api.upload(mark, "seven-b", duplicates = "save")

        usage.bytesByUser(listOf(UserId(mark))) shouldBe mapOf(UserId(mark) to 16L)
    }

    @Test
    fun `a file several users have counts in full for each of them`() {
        saveAll(mark, "seven-b")
        saveAll(anna, "seven-b", "four")
        val nobody = UUID.randomUUID()

        usage.bytesByUser(listOf(UserId(mark), UserId(anna), UserId(nobody))) shouldBe
            mapOf(UserId(mark) to 7L, UserId(anna) to 11L)
    }

    @Test
    fun `images in the trash still count, compressed ones as stored`() {
        val (trashed) = saveAll(mark, "seven-b")
        api.upload(mark, "nine-byte", mode = "compressed")
        api.post(mark, "/api/v1/items/trash", ids(trashed))

        // The fake stores a compressed file as "webp:1024:95:" + 10 bytes: 23 bytes.
        usage.bytesByUser(listOf(UserId(mark))) shouldBe mapOf(UserId(mark) to 30L)
    }
}
