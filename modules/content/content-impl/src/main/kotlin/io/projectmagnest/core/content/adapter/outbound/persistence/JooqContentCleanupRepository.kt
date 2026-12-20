package io.projectmagnest.core.content.adapter.outbound.persistence

import io.projectmagnest.core.content.adapter.outbound.persistence.jooq.tables.references.COLLECTION
import io.projectmagnest.core.content.adapter.outbound.persistence.jooq.tables.references.ITEM
import io.projectmagnest.core.content.application.port.ContentCleanupRepository
import org.jooq.DSLContext
import org.jooq.impl.DSL.select
import org.springframework.stereotype.Repository
import java.time.Instant
import java.util.UUID

/** Removes rows for good; `image_item` and `collection_item` rows go with them (`ON DELETE CASCADE`). */
@Repository
class JooqContentCleanupRepository(
    private val dsl: DSLContext,
) : ContentCleanupRepository {
    override fun deleteItemsTrashedBefore(
        before: Instant,
        limit: Int,
    ): Int =
        dsl
            .deleteFrom(ITEM)
            .where(ITEM.ID.`in`(select(ITEM.ID).from(ITEM).where(ITEM.DELETED_AT.lt(before.utc())).limit(limit)))
            .execute()

    override fun deleteCollectionsTrashedBefore(
        before: Instant,
        limit: Int,
    ): Int =
        dsl
            .deleteFrom(COLLECTION)
            .where(
                COLLECTION.ID.`in`(
                    select(COLLECTION.ID).from(COLLECTION).where(COLLECTION.DELETED_AT.lt(before.utc())).limit(limit),
                ),
            ).execute()

    override fun deleteEverythingOf(owner: UUID) {
        dsl.deleteFrom(COLLECTION).where(COLLECTION.OWNER_ID.eq(owner)).execute()
        dsl.deleteFrom(ITEM).where(ITEM.OWNER_ID.eq(owner)).execute()
    }
}
