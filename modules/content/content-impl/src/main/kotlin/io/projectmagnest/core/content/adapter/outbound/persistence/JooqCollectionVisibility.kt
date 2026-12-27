package io.projectmagnest.core.content.adapter.outbound.persistence

import io.projectmagnest.core.content.adapter.outbound.persistence.jooq.tables.references.COLLECTION
import io.projectmagnest.core.content.adapter.outbound.persistence.jooq.tables.references.COLLECTION_ITEM
import io.projectmagnest.core.content.adapter.outbound.persistence.jooq.tables.references.ITEM
import io.projectmagnest.core.content.application.port.CollectionVisibility
import io.projectmagnest.core.content.domain.TrashDates
import org.jooq.Condition
import org.jooq.DSLContext
import org.jooq.impl.DSL.notExists
import org.jooq.impl.DSL.select
import org.jooq.impl.DSL.selectOne
import org.springframework.stereotype.Repository
import java.time.Instant
import java.util.UUID

/**
 * `content.collection.hidden_at` and the counts around hiding. Images that go to the trash with a collection get the
 * collection's `deleted_at`, which is how restoring finds them again.
 */
@Repository
class JooqCollectionVisibility(
    private val dsl: DSLContext,
) : CollectionVisibility {
    override fun setHidden(
        owner: UUID,
        id: UUID,
        hiddenAt: Instant?,
    ): Boolean? {
        val before =
            dsl
                .select(COLLECTION.HIDDEN_AT)
                .from(COLLECTION)
                .where(live(owner, id))
                .forUpdate()
                .fetchOptional()
                .orElse(null) ?: return null
        val wasHidden = before.value1() != null
        if (wasHidden != (hiddenAt != null)) {
            dsl
                .update(COLLECTION)
                .set(COLLECTION.HIDDEN_AT, hiddenAt?.utc())
                .where(live(owner, id))
                .execute()
        }
        return wasHidden
    }

    override fun countShownOnlyBy(collectionId: UUID): Long =
        countOf(collectionId, notIn(otherCollections(collectionId).and(OTHER.HIDDEN_AT.isNull)))

    override fun countOnlyIn(collectionId: UUID): Long = countOf(collectionId, notIn(otherCollections(collectionId)))

    override fun trashImagesOnlyIn(
        owner: UUID,
        collectionId: UUID,
        dates: TrashDates,
    ) {
        dsl
            .update(ITEM)
            .set(ITEM.DELETED_AT, dates.deletedAt.utc())
            .set(ITEM.PURGE_AT, dates.purgeAt.utc())
            .where(ITEM.OWNER_ID.eq(owner))
            .and(ITEM.DELETED_AT.isNull)
            .and(
                ITEM.ID.`in`(
                    select(COLLECTION_ITEM.ITEM_ID)
                        .from(COLLECTION_ITEM)
                        .where(COLLECTION_ITEM.COLLECTION_ID.eq(collectionId)),
                ),
            ).and(notIn(otherCollections(collectionId)))
            .execute()
    }

    override fun restoreImagesTrashedWith(
        owner: UUID,
        collectionId: UUID,
    ) {
        dsl
            .update(ITEM)
            .setNull(ITEM.DELETED_AT)
            .setNull(ITEM.PURGE_AT)
            .from(COLLECTION_ITEM, COLLECTION)
            .where(COLLECTION_ITEM.ITEM_ID.eq(ITEM.ID))
            .and(COLLECTION.ID.eq(COLLECTION_ITEM.COLLECTION_ID))
            .and(COLLECTION.ID.eq(collectionId))
            .and(COLLECTION.OWNER_ID.eq(owner))
            .and(ITEM.OWNER_ID.eq(owner))
            .and(ITEM.DELETED_AT.eq(COLLECTION.DELETED_AT))
            .execute()
    }

    private fun countOf(
        collectionId: UUID,
        condition: Condition,
    ): Long =
        dsl
            .fetchCount(
                dsl
                    .selectOne()
                    .from(COLLECTION_ITEM)
                    .join(ITEM)
                    .on(ITEM.ID.eq(COLLECTION_ITEM.ITEM_ID))
                    .where(COLLECTION_ITEM.COLLECTION_ID.eq(collectionId))
                    .and(ITEM.DELETED_AT.isNull)
                    .and(condition),
            ).toLong()

    private companion object {
        val OTHER_ROW = COLLECTION_ITEM.`as`("other_row")
        val OTHER = COLLECTION.`as`("other_collection")

        /** A row of [ITEM] in a collection other than [collectionId], outside the trash. */
        fun otherCollections(collectionId: UUID): Condition =
            OTHER_ROW.ITEM_ID
                .eq(ITEM.ID)
                .and(OTHER_ROW.COLLECTION_ID.ne(collectionId))
                .and(OTHER.DELETED_AT.isNull)

        fun notIn(rows: Condition): Condition =
            notExists(
                selectOne()
                    .from(OTHER_ROW)
                    .join(OTHER)
                    .on(OTHER.ID.eq(OTHER_ROW.COLLECTION_ID))
                    .where(rows),
            )

        fun live(
            owner: UUID,
            id: UUID,
        ): Condition =
            COLLECTION.ID
                .eq(id)
                .and(COLLECTION.OWNER_ID.eq(owner))
                .and(COLLECTION.DELETED_AT.isNull)
    }
}
