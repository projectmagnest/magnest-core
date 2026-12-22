package io.projectmagnest.core.content.adapter.outbound.persistence

import io.projectmagnest.core.content.adapter.outbound.persistence.jooq.tables.references.COLLECTION
import io.projectmagnest.core.content.adapter.outbound.persistence.jooq.tables.references.COMPRESSION_RUN
import io.projectmagnest.core.content.adapter.outbound.persistence.jooq.tables.references.ITEM
import io.projectmagnest.core.content.adapter.outbound.persistence.jooq.tables.references.UPLOAD_REQUEST
import io.projectmagnest.core.content.application.port.ContentCleanupRepository
import io.projectmagnest.core.content.domain.DeletedImages
import org.jooq.DSLContext
import org.springframework.stereotype.Repository
import org.springframework.transaction.annotation.Transactional
import java.time.Instant
import java.util.UUID

/**
 * Removes rows for good; `image_item` and `collection_item` rows go with them (`ON DELETE CASCADE`). What is due is
 * found with `item_purge_idx` and `collection_purge_idx`.
 */
@Repository
class JooqContentCleanupRepository(
    private val dsl: DSLContext,
) : ContentCleanupRepository {
    @Transactional
    override fun deleteItemsDue(
        now: Instant,
        limit: Int,
    ): DeletedImages = dsl.deleteTrashedItems(ITEM.PURGE_AT.le(now.utc()), limit)

    @Transactional
    override fun deleteCollectionsDue(
        now: Instant,
        limit: Int,
    ): Int = dsl.deleteTrashedCollections(COLLECTION.PURGE_AT.le(now.utc()), limit)

    override fun deleteEverythingOf(owner: UUID) {
        dsl.deleteFrom(COLLECTION).where(COLLECTION.OWNER_ID.eq(owner)).execute()
        dsl.deleteFrom(ITEM).where(ITEM.OWNER_ID.eq(owner)).execute()
        dsl.deleteFrom(UPLOAD_REQUEST).where(UPLOAD_REQUEST.OWNER_ID.eq(owner)).execute()
        dsl.deleteFrom(COMPRESSION_RUN).where(COMPRESSION_RUN.OWNER_ID.eq(owner)).execute()
    }
}
