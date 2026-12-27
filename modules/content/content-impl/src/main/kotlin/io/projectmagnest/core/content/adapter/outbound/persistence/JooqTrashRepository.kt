package io.projectmagnest.core.content.adapter.outbound.persistence

import io.projectmagnest.core.common.paging.Page
import io.projectmagnest.core.common.paging.PageRequest
import io.projectmagnest.core.content.adapter.outbound.persistence.jooq.tables.references.COLLECTION
import io.projectmagnest.core.content.adapter.outbound.persistence.jooq.tables.references.COLLECTION_ITEM
import io.projectmagnest.core.content.adapter.outbound.persistence.jooq.tables.references.ITEM
import io.projectmagnest.core.content.application.port.TrashRepository
import io.projectmagnest.core.content.domain.DeletedImages
import io.projectmagnest.core.content.domain.TrashCounts
import io.projectmagnest.core.content.domain.TrashedCollection
import io.projectmagnest.core.content.domain.TrashedImage
import io.projectmagnest.core.persistence.KeysetListing
import io.projectmagnest.core.persistence.SortKey
import org.jooq.DSLContext
import org.jooq.Field
import org.jooq.impl.DSL.field
import org.jooq.impl.DSL.selectCount
import org.springframework.stereotype.Repository
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

/** The trash of one owner: lists by `item_trash_idx` and `collection_trash_idx`, last deleted first. */
@Repository
class JooqTrashRepository(
    private val dsl: DSLContext,
) : TrashRepository {
    private val details = CollectionDetailsReader(dsl)

    private val imageList =
        KeysetListing(
            "trash-items",
            SortKey.timestamp("deleted-at", ITEM.DELETED_AT, nullsExcludedByFilter = true).desc(),
            SortKey.uuid("id", ITEM.ID).desc(),
        )
    private val collectionList =
        KeysetListing(
            "trash-collections",
            SortKey.timestamp("deleted-at", COLLECTION.DELETED_AT, nullsExcludedByFilter = true).desc(),
            SortKey.uuid("id", COLLECTION.ID).desc(),
        )

    override fun counts(owner: UUID): TrashCounts =
        TrashCounts(
            images = dsl.fetchCount(ITEM, ITEM.OWNER_ID.eq(owner).and(ITEM_IN_TRASH)).toLong(),
            collections = dsl.fetchCount(COLLECTION, COLLECTION.OWNER_ID.eq(owner).and(COLLECTION_IN_TRASH)).toLong(),
        )

    override fun images(
        owner: UUID,
        request: PageRequest,
    ): Page<TrashedImage> =
        imageList
            .fetch(request, mapOf("owner" to owner.toString())) { keyColumns ->
                dsl
                    .select(IMAGE_FIELDS + ITEM.DELETED_AT + ITEM.PURGE_AT + keyColumns)
                    .from(IMAGES)
                    .where(ITEM.OWNER_ID.eq(owner))
                    .and(ITEM_IN_TRASH)
            }.map { TrashedImage(it.toImage(), it.itemTrashDates()) }

    override fun collections(
        owner: UUID,
        request: PageRequest,
    ): Page<TrashedCollection> {
        val columns =
            listOf(
                COLLECTION.ID,
                COLLECTION.NAME,
                COLLECTION.DELETED_AT,
                COLLECTION.PURGE_AT,
                COLLECTION.HIDDEN_AT,
                IMAGE_COUNT,
                TRASHED_WITH_IT,
            )
        val page =
            collectionList.fetch(request, mapOf("owner" to owner.toString())) { keyColumns ->
                dsl
                    .select(columns + keyColumns)
                    .from(COLLECTION)
                    .where(COLLECTION.OWNER_ID.eq(owner))
                    .and(COLLECTION_IN_TRASH)
            }
        val newest = details.newestImages(page.items.map { it.get(COLLECTION.ID)!! })
        return page.map {
            val id = it.get(COLLECTION.ID)!!
            TrashedCollection(
                id = id,
                name = it.get(COLLECTION.NAME)!!,
                imageCount = it.get(IMAGE_COUNT).toLong(),
                newestImages = newest[id].orEmpty(),
                dates = it.collectionTrashDates(),
                hidden = it.get(COLLECTION.HIDDEN_AT) != null,
                imagesTrashedWithIt = it.get(TRASHED_WITH_IT).toLong(),
            )
        }
    }

    override fun findImage(
        owner: UUID,
        id: UUID,
    ): TrashedImage? =
        dsl
            .select(IMAGE_FIELDS + ITEM.DELETED_AT + ITEM.PURGE_AT)
            .from(IMAGES)
            .where(ITEM.ID.eq(id))
            .and(ITEM.OWNER_ID.eq(owner))
            .and(ITEM_IN_TRASH)
            .fetchOne { TrashedImage(it.toImage(), it.itemTrashDates()) }

    @Transactional
    override fun deleteImages(
        owner: UUID,
        ids: Set<UUID>,
    ): Set<UUID> = dsl.deleteTrashedItems(ITEM.OWNER_ID.eq(owner).and(ITEM.ID.`in`(ids)), ids.size).files

    @Transactional
    override fun deleteImagesOf(
        owner: UUID,
        limit: Int,
    ): DeletedImages = dsl.deleteTrashedItems(ITEM.OWNER_ID.eq(owner), limit)

    override fun deleteCollection(
        owner: UUID,
        id: UUID,
    ): Boolean =
        dsl
            .deleteFrom(COLLECTION)
            .where(COLLECTION.ID.eq(id))
            .and(COLLECTION.OWNER_ID.eq(owner))
            .and(COLLECTION_IN_TRASH)
            .execute() > 0

    override fun deleteCollectionsOf(
        owner: UUID,
        limit: Int,
    ): Int = dsl.deleteTrashedCollections(COLLECTION.OWNER_ID.eq(owner), limit)

    private companion object {
        /** Images in the collection that are not in the trash themselves. */
        val IMAGE_COUNT: Field<Int> =
            field(
                selectCount()
                    .from(COLLECTION_ITEM)
                    .join(ITEM)
                    .on(ITEM.ID.eq(COLLECTION_ITEM.ITEM_ID))
                    .where(COLLECTION_ITEM.COLLECTION_ID.eq(COLLECTION.ID))
                    .and(ITEM.DELETED_AT.isNull),
            ).`as`("image_count")

        /** Images that went to the trash with the collection: in the trash since the same moment (CORE-HID-6). */
        val TRASHED_WITH_IT: Field<Int> =
            field(
                selectCount()
                    .from(COLLECTION_ITEM)
                    .join(ITEM)
                    .on(ITEM.ID.eq(COLLECTION_ITEM.ITEM_ID))
                    .where(COLLECTION_ITEM.COLLECTION_ID.eq(COLLECTION.ID))
                    .and(ITEM.DELETED_AT.eq(COLLECTION.DELETED_AT)),
            ).`as`("trashed_with_it")
    }
}
