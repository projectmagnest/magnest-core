package io.projectmagnest.core.content.adapter.inbound.schedule

import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import io.projectmagnest.core.content.adapter.inbound.rest.ContentComponentTestBase
import io.projectmagnest.core.content.ids
import io.projectmagnest.core.storage.api.FileUsage
import io.projectmagnest.core.storage.api.StoredFileId
import io.projectmagnest.core.testing.ComponentTest
import io.projectmagnest.core.users.api.UserId
import io.projectmagnest.core.users.api.UserPurged
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.context.ApplicationEventPublisher
import org.springframework.transaction.support.TransactionTemplate
import java.time.Duration

@ComponentTest
class ContentCleanupComponentTest(
    @Autowired private val job: ContentCleanupJob,
    @Autowired private val usage: FileUsage,
    @Autowired private val events: ApplicationEventPublisher,
    @Autowired private val transactions: TransactionTemplate,
) : ContentComponentTestBase() {
    private fun count(table: String) = dsl.fetchCount(dsl.selectFrom(table))

    @Test
    @Tag("CORE-ITEM-7")
    @Tag("CORE-COL-7")
    @Tag("CORE-TRASH-5")
    fun `items and collections are removed for good 30 days after they went to the trash, with their places`() {
        val skies = api.createCollection(mark, "Skies")
        val moons = api.createCollection(mark, "Moons")
        val (a, b) = saveAll(mark, "a", "b", collectionId = moons)
        api.post(mark, "/api/v1/items/trash", ids(a))
        api.mockDelete(mark, "/api/v1/collections/$skies")
        clock.advance(Duration.ofDays(29))
        api.mockDelete(mark, "/api/v1/collections/$moons")

        clock.advance(Duration.ofDays(1).plusSeconds(1))
        job.run()

        count("content.item") shouldBe 1
        count("content.collection") shouldBe 1
        count("content.collection_item") shouldBe 1
        dsl.fetchValue("SELECT id FROM content.item") shouldBe b
    }

    @Test
    fun `storage learns which files items still point to, items in the trash included`() {
        val (a, b) = saveAll(mark, "a", "b")
        api.post(mark, "/api/v1/items/trash", ids(b))
        val files = storage.stored.keys.toSet()
        val unknown = StoredFileId(java.util.UUID.randomUUID())

        usage.inUse(files + unknown) shouldBe files
        clock.advance(Duration.ofDays(31))
        job.run()
        usage.inUse(files).size shouldBe 1
        storage.stored.size shouldBe 1
        api.walk(mark, "/api/v1/library/items") shouldContainExactly listOf(a)
    }

    @Test
    @Tag("CORE-USER-10")
    fun `an account removed for good takes its items and collections, and nobody else's`() {
        val skies = api.createCollection(mark, "Skies")
        saveAll(mark, "a", "b", collectionId = skies)
        val (kept) = saveAll(anna, "x")

        transactions.executeWithoutResult { events.publishEvent(UserPurged(UserId(mark))) }

        count("content.item") shouldBe 1
        count("content.collection") shouldBe 0
        api.walk(anna, "/api/v1/library/items") shouldContainExactly listOf(kept)
    }

    @Test
    @Tag("CORE-TRASH-5")
    @Tag("CORE-TRASH-6")
    fun `the date fixed when something was moved counts, not the setting of today`() {
        val (short, normal, long) = saveAll(mark, "short", "normal", "long")
        val old = api.createCollection(mark, "Old")
        api.post(mark, "/api/v1/items/trash", ids(short, normal, long))
        api.mockDelete(mark, "/api/v1/collections/$old")
        // As if they had been moved while the server kept things for 10 and for 90 days.
        dsl.execute("UPDATE content.item SET purge_at = deleted_at + interval '10 days' WHERE id = ?", short)
        dsl.execute("UPDATE content.item SET purge_at = deleted_at + interval '90 days' WHERE id = ?", long)
        dsl.execute("UPDATE content.collection SET purge_at = deleted_at + interval '10 days' WHERE id = ?", old)

        clock.advance(Duration.ofDays(10))
        job.run()
        api.walkTrashedImages(mark) shouldContainExactlyInAnyOrder listOf(long, normal)
        api.walk(mark, "/api/v1/trash/collections") shouldBe emptyList()

        clock.advance(Duration.ofDays(20))
        job.run()
        api.walkTrashedImages(mark) shouldContainExactly listOf(long)
        clock.advance(Duration.ofDays(60))
        job.run()
        api.walkTrashedImages(mark) shouldBe emptyList()
    }

    @Test
    @Tag("CORE-TRASH-5")
    fun `after a start the clean-up catches up on what fell due while the server was off`() {
        val (a) = saveAll(mark, "a")
        api.post(mark, "/api/v1/items/trash", ids(a))
        clock.advance(Duration.ofDays(45))

        job.afterStart()

        count("content.item") shouldBe 0
        storage.stored.size shouldBe 0
    }
}
