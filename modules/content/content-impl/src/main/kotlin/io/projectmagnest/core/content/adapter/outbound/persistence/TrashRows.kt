package io.projectmagnest.core.content.adapter.outbound.persistence

import io.projectmagnest.core.content.adapter.outbound.persistence.jooq.tables.references.COLLECTION
import io.projectmagnest.core.content.adapter.outbound.persistence.jooq.tables.references.IMAGE_ITEM
import io.projectmagnest.core.content.adapter.outbound.persistence.jooq.tables.references.ITEM
import io.projectmagnest.core.content.domain.DeletedImages
import io.projectmagnest.core.content.domain.TrashDates
import org.jooq.Condition
import org.jooq.DSLContext
import org.jooq.Record
import org.jooq.impl.DSL.select

/** Items in the trash. */
internal val ITEM_IN_TRASH: Condition = ITEM.DELETED_AT.isNotNull

/** Collections in the trash. */
internal val COLLECTION_IN_TRASH: Condition = COLLECTION.DELETED_AT.isNotNull

internal fun Record.itemTrashDates(): TrashDates =
    TrashDates(get(ITEM.DELETED_AT)!!.toInstant(), get(ITEM.PURGE_AT)!!.toInstant())

internal fun Record.collectionTrashDates(): TrashDates =
    TrashDates(get(COLLECTION.DELETED_AT)!!.toInstant(), get(COLLECTION.PURGE_AT)!!.toInstant())

/**
 * Deletes up to [limit] items in the trash that match [condition] and answers their stored files, read before the
 * rows go (`image_item` and `collection_item` rows go with them, `ON DELETE CASCADE`). The caller runs this in a
 * transaction: the rows are locked first, so an item restored at the same moment is either restored or deleted.
 */
internal fun DSLContext.deleteTrashedItems(
    condition: Condition,
    limit: Int,
): DeletedImages {
    val rows =
        select(ITEM.ID, IMAGE_ITEM.FILE_ID)
            .from(ITEM.leftJoin(IMAGE_ITEM).on(IMAGE_ITEM.ITEM_ID.eq(ITEM.ID)))
            .where(condition)
            .and(ITEM_IN_TRASH)
            .orderBy(ITEM.ID)
            .limit(limit)
            .forUpdate()
            .of(ITEM)
            .fetch()
    if (rows.isEmpty()) return DeletedImages(0, emptySet())
    val ids = rows.map { it.value1()!! }
    val count = deleteFrom(ITEM).where(ITEM.ID.`in`(ids)).and(ITEM_IN_TRASH).execute()
    return DeletedImages(count, rows.mapNotNull { it.value2() }.toSet())
}

/** Deletes up to [limit] collections in the trash that match [condition]; their images stay. */
internal fun DSLContext.deleteTrashedCollections(
    condition: Condition,
    limit: Int,
): Int =
    deleteFrom(COLLECTION)
        .where(
            COLLECTION.ID.`in`(
                select(COLLECTION.ID)
                    .from(COLLECTION)
                    .where(condition)
                    .and(COLLECTION_IN_TRASH)
                    .limit(limit),
            ),
        ).and(COLLECTION_IN_TRASH)
        .execute()
