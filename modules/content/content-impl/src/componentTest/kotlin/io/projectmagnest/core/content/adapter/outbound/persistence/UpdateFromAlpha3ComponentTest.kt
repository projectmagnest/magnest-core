package io.projectmagnest.core.content.adapter.outbound.persistence

import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.projectmagnest.core.content.ContentClient
import io.projectmagnest.core.content.adapter.outbound.persistence.jooq.tables.references.COLLECTION
import io.projectmagnest.core.content.adapter.outbound.persistence.jooq.tables.references.COLLECTION_ITEM
import io.projectmagnest.core.content.adapter.outbound.persistence.jooq.tables.references.IMAGE_ITEM
import io.projectmagnest.core.content.adapter.outbound.persistence.jooq.tables.references.ITEM
import io.projectmagnest.core.content.elementsList
import io.projectmagnest.core.content.idList
import io.projectmagnest.core.testing.ComponentTest
import org.flywaydb.core.Flyway
import org.flywaydb.core.api.MigrationVersion
import org.jooq.DSLContext
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.test.context.TestPropertySource
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID
import kotlin.random.Random

/**
 * Updating from release 0.1.0-alpha.3: its own database starts at that release's last content migration, gets
 * real-looking data, is updated to the newest migrations, and every list a user sees must then answer exactly what
 * that data meant before: library, counts, Unsorted, collections (order, counts, covers), collection grids, trash.
 */
@ComponentTest
// The jobs that run after the start would read tables the old release does not have yet: as for a server command,
// none are started (magnest.command).
@TestPropertySource(properties = ["spring.flyway.target=$ALPHA_3_LAST", "magnest.command=update-test"])
class UpdateFromAlpha3ComponentTest {
    @Autowired private lateinit var dsl: DSLContext

    @Autowired private lateinit var flyway: Flyway

    @Autowired private lateinit var api: ContentClient

    private val random = Random(20261227)
    private val start = Instant.parse("2026-10-01T08:00:00Z")
    private val items = mutableListOf<OldItem>()
    private val collections = mutableListOf<OldCollection>()

    @Test
    fun `libraries look exactly the same after the update`() {
        listOf(MARK to 300, ANNA to 40).forEach { (owner, count) -> seed(owner, count) }
        dsl.fetchValue("SELECT max(version) FROM public.flyway_schema_history WHERE type = 'SQL'") shouldBe
            ALPHA_3_LAST

        Flyway
            .configure()
            .configuration(flyway.configuration)
            .target(MigrationVersion.LATEST)
            .load()
            .migrate()

        dsl.fetchCount(COLLECTION_ITEM, COLLECTION_ITEM.SECTION_ID.isNotNull) shouldBe 0
        dsl.fetchCount(COLLECTION, COLLECTION.HIDDEN_AT.isNotNull) shouldBe 0
        listOf(MARK, ANNA).forEach { expectSameAsBefore(it) }
    }

    private fun expectSameAsBefore(owner: UUID) {
        val own = items.filter { it.owner == owner }
        val live = own.filter { !it.trashed }
        val liveCollections = collections.filter { it.owner == owner && !it.trashed }
        val unsorted = live.filter { item -> liveCollections.none { item.id in it.added } }

        api.walk(owner, "/api/v1/library/items", limit = 100) shouldContainExactly live.newestFirst()
        api.walk(owner, "/api/v1/library/unsorted/items", limit = 100) shouldContainExactly unsorted.newestFirst()
        api.getJson(owner, "/api/v1/library/counts").let {
            it["images"].asLong() shouldBe live.size.toLong()
            it["unsorted"].asLong() shouldBe unsorted.size.toLong()
        }
        val listed = api.walk(owner, "/api/v1/collections", limit = 100)
        listed shouldContainExactly
            liveCollections
                .sortedWith(
                    compareByDescending<OldCollection> { it.sortAt }.thenByDescending { it.id.toString() },
                ).map { it.id }
        val pages = api.getJson(owner, "/api/v1/collections?limit=100")["items"].elementsList()
        liveCollections.forEach { collection ->
            val inIt = collection.added.filterKeys { id -> live.any { it.id == id } }
            val grid =
                inIt.entries
                    .sortedWith(
                        compareByDescending<Map.Entry<UUID, Instant>> { it.value }
                            .thenByDescending { it.key.toString() },
                    ).map { it.key }
            val entry = pages.first { it["id"].asString() == collection.id.toString() }
            entry["name"].asString() shouldBe collection.name
            entry["imageCount"].asLong() shouldBe grid.size.toLong()
            entry["newestImages"].idList() shouldContainExactly grid.take(6)
            api.walk(owner, "/api/v1/collections/${collection.id}/items", limit = 100) shouldContainExactly grid
        }
        api.getJson(owner, "/api/v1/trash").let {
            it["images"].asLong() shouldBe own.count { item -> item.trashed }.toLong()
            it["collections"].asLong() shouldBe
                collections.count { c -> c.owner == owner && c.trashed }.toLong()
        }
        live.take(5).forEach { item ->
            api.getJson(owner, "/api/v1/items/${item.id}?in=library").let {
                it["image"]["id"].asString() shouldBe item.id.toString()
                it["collections"].size() shouldBe liveCollections.count { c -> item.id in c.added }
                it["count"].asLong() shouldBe live.size.toLong()
            }
        }
    }

    /** Images over three months, collections that overlap, one empty, some of both in the trash. */
    private fun seed(
        owner: UUID,
        count: Int,
    ) {
        val own =
            (0 until count).map { index ->
                val savedAt = start.plus(Duration.ofMinutes(index * 431L + random.nextLong(0, 60)))
                OldItem(UUID.randomUUID(), owner, savedAt, trashed = random.nextInt(20) == 0).also { insertItem(it) }
            }
        items += own
        val names = listOf("Autumn palette", "Night skies", "Patterns", "Memes", "Portraits", "Workshop ideas")
        names.forEachIndexed { index, name ->
            val created = start.plus(Duration.ofDays(index * 3L))
            val collection = OldCollection(UUID.randomUUID(), owner, name, created, trashed = index == 4)
            if (index != 5) {
                own.filter { it.savedAt > created && random.nextInt(4) == 0 }.forEach {
                    collection.added[it.id] = it.savedAt.plus(Duration.ofSeconds(random.nextLong(0, 86_400)))
                }
            }
            collections += collection
            insertCollection(collection)
        }
    }

    private fun insertItem(item: OldItem) {
        val time = item.savedAt.atOffset(ZoneOffset.UTC)
        val deletedAt = if (item.trashed) time.plusDays(1) else null
        dsl
            .insertInto(ITEM)
            .set(ITEM.ID, item.id)
            .set(ITEM.OWNER_ID, item.owner)
            .set(ITEM.MEDIA_TYPE, "image")
            .set(ITEM.TITLE, if (random.nextInt(5) == 0) "Title ${item.id.toString().take(4)}" else null)
            .set(ITEM.FILE_NAME, "IMG_${random.nextInt(9999)}.jpg")
            .set(ITEM.CREATED_AT, time)
            .set(ITEM.UPDATED_AT, time)
            .set(ITEM.DELETED_AT, deletedAt)
            .set(ITEM.PURGE_AT, deletedAt?.plusDays(30))
            .execute()
        val compressed = random.nextBoolean()
        dsl
            .insertInto(IMAGE_ITEM)
            .set(IMAGE_ITEM.ITEM_ID, item.id)
            .set(IMAGE_ITEM.FILE_ID, UUID.randomUUID())
            .set(IMAGE_ITEM.FORMAT, if (compressed) "webp" else "jpeg")
            .set(IMAGE_ITEM.WIDTH, random.nextInt(400, 4000))
            .set(IMAGE_ITEM.HEIGHT, random.nextInt(400, 4000))
            .set(IMAGE_ITEM.SIZE, random.nextLong(50_000, 9_000_000))
            .set(IMAGE_ITEM.ANIMATED, false)
            .set(IMAGE_ITEM.ANIMATED_PREVIEW, false)
            .set(IMAGE_ITEM.STORED_AS, if (compressed) "compressed" else "original")
            .set(IMAGE_ITEM.COMPRESS_MAX_SIDE, if (compressed) 2560 else null)
            .set(IMAGE_ITEM.COMPRESS_QUALITY, if (compressed) 90 else null)
            .execute()
    }

    private fun insertCollection(collection: OldCollection) {
        val deletedAt = if (collection.trashed) collection.createdAt.plus(Duration.ofDays(40)) else null
        dsl
            .insertInto(COLLECTION)
            .set(COLLECTION.ID, collection.id)
            .set(COLLECTION.OWNER_ID, collection.owner)
            .set(COLLECTION.NAME, collection.name)
            .set(COLLECTION.CREATED_AT, collection.createdAt.atOffset(ZoneOffset.UTC))
            .set(COLLECTION.SORT_AT, collection.sortAt.atOffset(ZoneOffset.UTC))
            .set(COLLECTION.DELETED_AT, deletedAt?.atOffset(ZoneOffset.UTC))
            .set(COLLECTION.PURGE_AT, deletedAt?.plus(Duration.ofDays(30))?.atOffset(ZoneOffset.UTC))
            .execute()
        collection.added.forEach { (itemId, addedAt) ->
            dsl
                .insertInto(COLLECTION_ITEM)
                .set(COLLECTION_ITEM.COLLECTION_ID, collection.id)
                .set(COLLECTION_ITEM.ITEM_ID, itemId)
                .set(COLLECTION_ITEM.ADDED_AT, addedAt.atOffset(ZoneOffset.UTC))
                .execute()
        }
    }

    private fun List<OldItem>.newestFirst() =
        sortedWith(compareByDescending<OldItem> { it.savedAt }.thenByDescending { it.id.toString() }).map { it.id }

    private data class OldItem(
        val id: UUID,
        val owner: UUID,
        val savedAt: Instant,
        val trashed: Boolean,
    )

    private class OldCollection(
        val id: UUID,
        val owner: UUID,
        val name: String,
        val createdAt: Instant,
        val trashed: Boolean,
    ) {
        val added = mutableMapOf<UUID, Instant>()

        /** As 0.1.0-alpha.3 kept it: the newest addition, else the creation. */
        val sortAt: Instant get() = (added.values + createdAt).max()
    }

    private companion object {
        val MARK: UUID = UUID.randomUUID()
        val ANNA: UUID = UUID.randomUUID()
    }
}

/** The last content migration of release 0.1.0-alpha.3. */
private const val ALPHA_3_LAST = "202612251500"
