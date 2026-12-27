package io.projectmagnest.core.content.adapter.outbound.persistence

import io.projectmagnest.core.content.adapter.outbound.persistence.jooq.tables.records.CollectionRecord
import io.projectmagnest.core.content.adapter.outbound.persistence.jooq.tables.references.COLLECTION
import io.projectmagnest.core.content.adapter.outbound.persistence.jooq.tables.references.COLLECTION_ITEM
import io.projectmagnest.core.content.adapter.outbound.persistence.jooq.tables.references.ITEM
import io.projectmagnest.core.content.adapter.outbound.persistence.jooq.tables.references.SECTION
import io.projectmagnest.core.content.domain.Collection
import io.projectmagnest.core.content.domain.ImageItem
import org.jooq.DSLContext
import org.jooq.impl.DSL.count
import org.jooq.impl.DSL.lateral
import java.util.UUID

/**
 * Completes collection rows with their image counts, section counts and newest images, one query each for a whole
 * page.
 */
internal class CollectionDetailsReader(
    private val dsl: DSLContext,
) {
    /** Adds the image count and the newest images, with one query each for all [rows]. */
    fun complete(rows: List<CollectionRecord>): List<Collection> {
        if (rows.isEmpty()) return emptyList()
        val ids = rows.map { it.id }
        val counts =
            dsl
                .select(COLLECTION_ITEM.COLLECTION_ID, count(), count().filterWhere(COLLECTION_ITEM.SECTION_ID.isNull))
                .from(COLLECTION_ITEM)
                .join(ITEM)
                .on(ITEM.ID.eq(COLLECTION_ITEM.ITEM_ID))
                .where(COLLECTION_ITEM.COLLECTION_ID.`in`(ids))
                .and(ITEM.DELETED_AT.isNull)
                .groupBy(COLLECTION_ITEM.COLLECTION_ID)
                .fetchMap({ it.value1()!! }, { it.value2().toLong() to it.value3().toLong() })
        val sectionCounts =
            dsl
                .select(SECTION.COLLECTION_ID, count())
                .from(SECTION)
                .where(SECTION.COLLECTION_ID.`in`(ids))
                .groupBy(SECTION.COLLECTION_ID)
                .fetchMap({ it.value1()!! }, { it.value2().toLong() })
        val newest = newestImages(ids)
        return rows.map { row ->
            Collection(
                id = row.id,
                name = row.name,
                description = row.description,
                createdAt = row.createdAt.toInstant(),
                imageCount = counts[row.id]?.first ?: 0,
                newestImages = newest[row.id].orEmpty(),
                sectionCount = sectionCounts[row.id] ?: 0,
                imagesOutsideSections = counts[row.id]?.second ?: 0,
                hidden = row.hiddenAt != null,
            )
        }
    }

    /**
     * Up to [NEWEST_IMAGES] images of each collection, newest addition first (CORE-COL-1): one `LATERAL` subquery per
     * collection, each read from `collection_item_order_idx`. Also for collections in the trash (CORE-TRASH-2).
     */
    fun newestImages(ids: List<UUID>): Map<UUID, List<ImageItem>> {
        val newest =
            dsl
                .select(IMAGE_FIELDS + COLLECTION_ITEM.ADDED_AT)
                .from(COLLECTION_IMAGES)
                .where(COLLECTION_ITEM.COLLECTION_ID.eq(COLLECTION.ID))
                .and(ITEM.DELETED_AT.isNull)
                .orderBy(COLLECTION_ITEM.ADDED_AT.desc(), COLLECTION_ITEM.ITEM_ID.desc())
                .limit(NEWEST_IMAGES)
                .asTable("newest")
        val collectionId = COLLECTION.ID.`as`("of_collection")
        return dsl
            .select(collectionId, newest.asterisk())
            .from(COLLECTION)
            .crossJoin(lateral(newest))
            .where(COLLECTION.ID.`in`(ids))
            .orderBy(COLLECTION.ID, newest.field(COLLECTION_ITEM.ADDED_AT)!!.desc(), newest.field(ITEM.ID)!!.desc())
            .fetch()
            .groupBy({ it.get(collectionId)!! }, { it.toImage(withAddedAt = true, from = newest) })
    }

    private companion object {
        const val NEWEST_IMAGES = 6
    }
}
