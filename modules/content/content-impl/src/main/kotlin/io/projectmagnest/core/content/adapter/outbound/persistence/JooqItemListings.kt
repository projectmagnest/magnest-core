package io.projectmagnest.core.content.adapter.outbound.persistence

import io.projectmagnest.core.common.paging.Page
import io.projectmagnest.core.common.paging.PageRequest
import io.projectmagnest.core.content.adapter.outbound.persistence.jooq.tables.references.COLLECTION
import io.projectmagnest.core.content.adapter.outbound.persistence.jooq.tables.references.COLLECTION_ITEM
import io.projectmagnest.core.content.adapter.outbound.persistence.jooq.tables.references.ITEM
import io.projectmagnest.core.content.application.port.ItemListings
import io.projectmagnest.core.content.domain.Grid
import io.projectmagnest.core.content.domain.ImageItem
import io.projectmagnest.core.content.domain.LibraryCounts
import io.projectmagnest.core.content.domain.Neighbours
import io.projectmagnest.core.persistence.KeysetListing
import io.projectmagnest.core.persistence.SortKey
import org.jooq.Condition
import org.jooq.DSLContext
import org.jooq.Field
import org.jooq.Table
import org.jooq.impl.DSL.count
import org.jooq.impl.DSL.notExists
import org.jooq.impl.DSL.row
import org.jooq.impl.DSL.selectOne
import org.springframework.stereotype.Repository
import java.time.OffsetDateTime
import java.util.UUID

/**
 * The grids of images. Library and Unsorted: index `item_library_idx`; a collection: `collection_item_order_idx`.
 * The library leaves hidden images out with [LibraryRule].
 * Neighbours (CORE-ITEM-2) use the same order as the lists.
 */
@Repository
class JooqItemListings(
    private val dsl: DSLContext,
) : ItemListings {
    private val libraryList = KeysetListing("library", *newestFirst())
    private val unsortedList = KeysetListing("unsorted", *newestFirst())
    private val collectionList =
        KeysetListing(
            "collection-items",
            SortKey.timestamp("added-at", COLLECTION_ITEM.ADDED_AT).desc(),
            SortKey.uuid("id", COLLECTION_ITEM.ITEM_ID).desc(),
        )

    /** A section's grid and "Not in a section": index `collection_item_section_idx`. */
    private val sectionList = KeysetListing("section-items", *newestAdditionFirst())
    private val outsideSectionsList = KeysetListing("outside-sections", *newestAdditionFirst())

    override fun library(
        owner: UUID,
        request: PageRequest,
    ): Page<ImageItem> =
        libraryList
            .fetch(request, mapOf("owner" to owner.toString())) { keyColumns ->
                dsl.select(IMAGE_FIELDS + keyColumns).from(IMAGES).where(inLibrary(owner))
            }.map { it.toImage() }

    override fun unsorted(
        owner: UUID,
        request: PageRequest,
    ): Page<ImageItem> =
        unsortedList
            .fetch(request, mapOf("owner" to owner.toString())) { keyColumns ->
                dsl
                    .select(IMAGE_FIELDS + keyColumns)
                    .from(IMAGES)
                    .where(live(owner))
                    .and(inNoCollection())
            }.map { it.toImage() }

    override fun collection(
        collectionId: UUID,
        request: PageRequest,
    ): Page<ImageItem> =
        collectionList
            .fetch(request, mapOf("collection" to collectionId.toString())) { keyColumns ->
                dsl
                    .select(IMAGE_FIELDS + COLLECTION_ITEM.ADDED_AT + keyColumns)
                    .from(COLLECTION_IMAGES)
                    .where(inCollection(collectionId))
            }.map { it.toImage(withAddedAt = true) }

    override fun section(
        collectionId: UUID,
        sectionId: UUID,
        request: PageRequest,
    ): Page<ImageItem> =
        sectionList
            .fetch(request, sectionFilters(collectionId, sectionId)) { keyColumns ->
                dsl
                    .select(IMAGE_FIELDS + COLLECTION_ITEM.ADDED_AT + keyColumns)
                    .from(COLLECTION_IMAGES)
                    .where(inSection(collectionId, sectionId))
            }.map { it.toImage(withAddedAt = true) }

    override fun outsideSections(
        collectionId: UUID,
        request: PageRequest,
    ): Page<ImageItem> =
        outsideSectionsList
            .fetch(request, mapOf("collection" to collectionId.toString())) { keyColumns ->
                dsl
                    .select(IMAGE_FIELDS + COLLECTION_ITEM.ADDED_AT + keyColumns)
                    .from(COLLECTION_IMAGES)
                    .where(outsideSectionsOf(collectionId))
            }.map { it.toImage(withAddedAt = true) }

    override fun counts(owner: UUID): LibraryCounts =
        dsl
            .select(count().filterWhere(LibraryRule.shownInLibrary(owner)), count().filterWhere(inNoCollection()))
            .from(ITEM)
            .where(live(owner))
            .fetchSingle { LibraryCounts(it.value1().toLong(), it.value2().toLong()) }

    override fun neighbours(
        item: ImageItem,
        grid: Grid,
    ): Neighbours =
        when (grid) {
            Grid.Library -> {
                around(IMAGES, inLibrary(item.owner), ITEM.CREATED_AT, ITEM.ID, item.savedAt.utc(), item.id)
            }

            Grid.Unsorted -> {
                if (isInNoCollection(item.id)) {
                    val condition = live(item.owner).and(inNoCollection())
                    around(IMAGES, condition, ITEM.CREATED_AT, ITEM.ID, item.savedAt.utc(), item.id)
                } else {
                    Neighbours.NONE
                }
            }

            is Grid.InCollection -> {
                aroundInCollection(grid.collectionId, inCollection(grid.collectionId), item.id)
            }

            is Grid.InSection -> {
                aroundInCollection(grid.collectionId, inSection(grid.collectionId, grid.sectionId), item.id)
            }

            is Grid.OutsideSections -> {
                aroundInCollection(grid.collectionId, outsideSectionsOf(grid.collectionId), item.id)
            }
        }

    /** Around [itemId] among the rows of [collectionId] that meet [grid]; none if the item is not one of them. */
    private fun aroundInCollection(
        collectionId: UUID,
        grid: Condition,
        itemId: UUID,
    ): Neighbours {
        val addedAt =
            dsl
                .select(COLLECTION_ITEM.ADDED_AT)
                .from(COLLECTION_IMAGES)
                .where(grid)
                .and(COLLECTION_ITEM.COLLECTION_ID.eq(collectionId))
                .and(COLLECTION_ITEM.ITEM_ID.eq(itemId))
                .fetchOne(COLLECTION_ITEM.ADDED_AT)
        return addedAt?.let {
            around(COLLECTION_IMAGES, grid, COLLECTION_ITEM.ADDED_AT, COLLECTION_ITEM.ITEM_ID, it, itemId)
        } ?: Neighbours.NONE
    }

    /**
     * Previous = the next newer one (the grid is newest first), next = the next older one. The position is the number
     * of newer images plus one (MOB-LIB-7), counted in the same query as the grid's size.
     */
    private fun around(
        from: Table<*>,
        condition: Condition,
        time: Field<OffsetDateTime?>,
        id: Field<UUID?>,
        currentTime: OffsetDateTime,
        currentId: UUID,
    ): Neighbours {
        val position = row(time, id)
        val previous =
            dsl
                .select(id)
                .from(from)
                .where(condition)
                .and(position.gt(currentTime, currentId))
                .orderBy(time.asc(), id.asc())
                .limit(1)
                .fetchOne(id)
        val next =
            dsl
                .select(id)
                .from(from)
                .where(condition)
                .and(position.lt(currentTime, currentId))
                .orderBy(time.desc(), id.desc())
                .limit(1)
                .fetchOne(id)
        val (newer, total) =
            dsl
                .select(count().filterWhere(position.gt(currentTime, currentId)), count())
                .from(from)
                .where(condition)
                .fetchSingle { it.value1().toLong() to it.value2().toLong() }
        return Neighbours(previous, next, position = newer + 1, count = total)
    }

    private fun isInNoCollection(itemId: UUID): Boolean =
        dsl.fetchExists(
            dsl
                .selectOne()
                .from(ITEM)
                .where(ITEM.ID.eq(itemId))
                .and(inNoCollection()),
        )

    private companion object {
        fun newestFirst() =
            arrayOf(
                SortKey.timestamp("saved-at", ITEM.CREATED_AT).desc(),
                SortKey.uuid("id", ITEM.ID).desc(),
            )

        fun newestAdditionFirst() =
            arrayOf(
                SortKey.timestamp("added-at", COLLECTION_ITEM.ADDED_AT).desc(),
                SortKey.uuid("id", COLLECTION_ITEM.ITEM_ID).desc(),
            )

        /** No collection outside the trash holds the item (CORE-COL-7, 8). */
        fun inNoCollection(): Condition =
            notExists(
                selectOne()
                    .from(COLLECTION_ITEM)
                    .join(COLLECTION)
                    .on(COLLECTION.ID.eq(COLLECTION_ITEM.COLLECTION_ID))
                    .where(COLLECTION_ITEM.ITEM_ID.eq(ITEM.ID))
                    .and(COLLECTION.DELETED_AT.isNull),
            )
    }
}

private fun sectionFilters(
    collectionId: UUID,
    sectionId: UUID,
) = mapOf("collection" to collectionId.toString(), "section" to sectionId.toString())

private fun live(owner: UUID): Condition = ITEM.OWNER_ID.eq(owner).and(ITEM.DELETED_AT.isNull)

/** The owner's images that the library shows: not in the trash and not hidden (CORE-HID-4). */
private fun inLibrary(owner: UUID): Condition = live(owner).and(LibraryRule.shownInLibrary(owner))

private fun inCollection(collectionId: UUID): Condition =
    COLLECTION_ITEM.COLLECTION_ID.eq(collectionId).and(ITEM.DELETED_AT.isNull)

private fun inSection(
    collectionId: UUID,
    sectionId: UUID,
): Condition = inCollection(collectionId).and(COLLECTION_ITEM.SECTION_ID.eq(sectionId))

private fun outsideSectionsOf(collectionId: UUID): Condition =
    inCollection(collectionId).and(COLLECTION_ITEM.SECTION_ID.isNull)
