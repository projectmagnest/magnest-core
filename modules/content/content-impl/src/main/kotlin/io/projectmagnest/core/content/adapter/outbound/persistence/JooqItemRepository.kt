package io.projectmagnest.core.content.adapter.outbound.persistence

import io.projectmagnest.core.content.adapter.outbound.persistence.JooqUploadRequestRepository.Companion.completeUpload
import io.projectmagnest.core.content.adapter.outbound.persistence.jooq.tables.references.COLLECTION
import io.projectmagnest.core.content.adapter.outbound.persistence.jooq.tables.references.COLLECTION_ITEM
import io.projectmagnest.core.content.adapter.outbound.persistence.jooq.tables.references.IMAGE_ITEM
import io.projectmagnest.core.content.adapter.outbound.persistence.jooq.tables.references.ITEM
import io.projectmagnest.core.content.adapter.outbound.persistence.jooq.tables.references.SECTION
import io.projectmagnest.core.content.application.port.ItemRepository
import io.projectmagnest.core.content.domain.CollectionRef
import io.projectmagnest.core.content.domain.Duplicate
import io.projectmagnest.core.content.domain.ImageItem
import io.projectmagnest.core.content.domain.NewImage
import io.projectmagnest.core.content.domain.SectionNotFoundException
import io.projectmagnest.core.content.domain.SectionRef
import io.projectmagnest.core.content.domain.TrashDates
import org.jooq.DSLContext
import org.jooq.impl.DSL.countDistinct
import org.jooq.impl.DSL.greatest
import org.jooq.impl.DSL.lower
import org.jooq.impl.DSL.`val`
import org.springframework.stereotype.Repository
import org.springframework.transaction.annotation.Transactional
import java.time.Instant
import java.util.UUID

/** Items in `content.item` and `content.image_item`. */
@Repository
class JooqItemRepository(
    private val dsl: DSLContext,
) : ItemRepository {
    @Transactional
    override fun insertImage(
        image: NewImage,
        collectionId: UUID?,
        sectionId: UUID?,
    ): Boolean {
        // Locks the collection so that it cannot go to the trash between the check and the insert.
        val collectionFound =
            collectionId == null ||
                dsl
                    .select(COLLECTION.ID)
                    .from(COLLECTION)
                    .where(COLLECTION.ID.eq(collectionId))
                    .and(COLLECTION.OWNER_ID.eq(image.owner))
                    .and(COLLECTION.DELETED_AT.isNull)
                    .forUpdate()
                    .fetchOne() != null
        if (collectionFound && collectionId != null && sectionId != null) {
            // Locks the section so that it cannot be deleted between the check and the insert.
            dsl
                .select(SECTION.ID)
                .from(SECTION)
                .where(SECTION.ID.eq(sectionId))
                .and(SECTION.COLLECTION_ID.eq(collectionId))
                .forShare()
                .fetchOne() ?: throw SectionNotFoundException()
        }
        if (collectionFound) {
            insert(image)
            collectionId?.let { addTo(it, sectionId, image) }
            dsl.completeUpload(image)
        }
        return collectionFound
    }

    private fun insert(image: NewImage) {
        val savedAt = image.savedAt.utc()
        dsl
            .insertInto(ITEM)
            .set(ITEM.ID, image.id)
            .set(ITEM.OWNER_ID, image.owner)
            .set(ITEM.MEDIA_TYPE, "image")
            .set(ITEM.FILE_NAME, image.fileName)
            .set(ITEM.SOURCE_URL, image.sourceUrl)
            .set(ITEM.CREATED_AT, savedAt)
            .set(ITEM.UPDATED_AT, savedAt)
            .execute()
        val file = image.file
        val compression = file.compression
        dsl
            .insertInto(IMAGE_ITEM)
            .set(IMAGE_ITEM.ITEM_ID, image.id)
            .set(IMAGE_ITEM.FILE_ID, file.fileId)
            .set(IMAGE_ITEM.FORMAT, file.format.stored)
            .set(IMAGE_ITEM.WIDTH, file.width)
            .set(IMAGE_ITEM.HEIGHT, file.height)
            .set(IMAGE_ITEM.SIZE, file.size)
            .set(IMAGE_ITEM.ANIMATED, file.animated)
            .set(IMAGE_ITEM.ANIMATED_PREVIEW, file.animatedPreview)
            .set(IMAGE_ITEM.SCREENSHOT, image.screenshot)
            .set(IMAGE_ITEM.SCREENSHOT_APP, image.screenshotApp)
            .set(IMAGE_ITEM.STORED_AS, compression.storedAs())
            .set(IMAGE_ITEM.COMPRESS_MAX_SIDE, compression?.maxSide)
            .set(IMAGE_ITEM.COMPRESS_QUALITY, compression?.quality)
            .set(IMAGE_ITEM.ORIGINAL_WIDTH, compression?.originalWidth)
            .set(IMAGE_ITEM.ORIGINAL_HEIGHT, compression?.originalHeight)
            .set(IMAGE_ITEM.ORIGINAL_SIZE, compression?.originalSize)
            .execute()
    }

    private fun addTo(
        collectionId: UUID,
        sectionId: UUID?,
        image: NewImage,
    ) {
        val savedAt = image.savedAt.utc()
        dsl
            .insertInto(COLLECTION_ITEM)
            .set(COLLECTION_ITEM.COLLECTION_ID, collectionId)
            .set(COLLECTION_ITEM.ITEM_ID, image.id)
            .set(COLLECTION_ITEM.ADDED_AT, savedAt)
            .set(COLLECTION_ITEM.SECTION_ID, sectionId)
            .execute()
        sectionId?.let { JooqSectionRepository(dsl).refreshOrder(setOf(it)) }
        dsl
            .update(COLLECTION)
            .set(COLLECTION.SORT_AT, greatest(COLLECTION.SORT_AT, `val`(savedAt)))
            .where(COLLECTION.ID.eq(collectionId))
            .execute()
    }

    override fun findImage(
        owner: UUID,
        id: UUID,
    ): ImageItem? =
        dsl
            .select(IMAGE_FIELDS)
            .from(IMAGES)
            .where(ITEM.ID.eq(id))
            .and(ITEM.OWNER_ID.eq(owner))
            .and(ITEM.DELETED_AT.isNull)
            .fetchOne { it.toImage() }

    override fun findDuplicate(
        owner: UUID,
        files: Set<UUID>,
    ): Duplicate? =
        dsl
            .select(ITEM.ID, ITEM.CREATED_AT, LibraryRule.hiddenIn(owner))
            .from(IMAGES)
            .where(ITEM.OWNER_ID.eq(owner))
            .and(ITEM.DELETED_AT.isNull)
            .and(IMAGE_ITEM.FILE_ID.`in`(files))
            .orderBy(ITEM.CREATED_AT.desc(), ITEM.ID.desc())
            .limit(1)
            .fetchOne { Duplicate(it.value1()!!, it.value2()!!.toInstant(), it.value3()) }

    override fun updateDetails(
        owner: UUID,
        id: UUID,
        title: String?,
        description: String?,
        now: Instant,
    ): Boolean =
        dsl
            .update(ITEM)
            .set(ITEM.TITLE, title)
            .set(ITEM.DESCRIPTION, description)
            .set(ITEM.UPDATED_AT, now.utc())
            .where(ITEM.ID.eq(id))
            .and(ITEM.OWNER_ID.eq(owner))
            .and(ITEM.DELETED_AT.isNull)
            .execute() > 0

    override fun trash(
        owner: UUID,
        ids: Set<UUID>,
        dates: TrashDates,
    ) {
        dsl
            .update(ITEM)
            .set(ITEM.DELETED_AT, dates.deletedAt.utc())
            .set(ITEM.PURGE_AT, dates.purgeAt.utc())
            .where(ITEM.ID.`in`(ids))
            .and(ITEM.OWNER_ID.eq(owner))
            .and(ITEM.DELETED_AT.isNull)
            .execute()
    }

    override fun restore(
        owner: UUID,
        ids: Set<UUID>,
    ) {
        dsl
            .update(ITEM)
            .setNull(ITEM.DELETED_AT)
            .setNull(ITEM.PURGE_AT)
            .where(ITEM.ID.`in`(ids))
            .and(ITEM.OWNER_ID.eq(owner))
            .and(ITEM.DELETED_AT.isNotNull)
            .execute()
    }

    override fun countInCollections(
        owner: UUID,
        ids: Set<UUID>,
    ): Int =
        dsl
            .select(countDistinct(COLLECTION_ITEM.ITEM_ID))
            .from(COLLECTION_ITEM)
            .join(COLLECTION)
            .on(COLLECTION.ID.eq(COLLECTION_ITEM.COLLECTION_ID))
            .where(COLLECTION_ITEM.ITEM_ID.`in`(ids))
            .and(COLLECTION.OWNER_ID.eq(owner))
            .and(COLLECTION.DELETED_AT.isNull)
            .fetchSingle()
            .value1()

    override fun collectionsOf(itemId: UUID): List<CollectionRef> =
        dsl
            .select(COLLECTION.ID, COLLECTION.NAME, SECTION.ID, SECTION.NAME)
            .from(COLLECTION_ITEM)
            .join(COLLECTION)
            .on(COLLECTION.ID.eq(COLLECTION_ITEM.COLLECTION_ID))
            .leftJoin(SECTION)
            .on(SECTION.ID.eq(COLLECTION_ITEM.SECTION_ID))
            .where(COLLECTION_ITEM.ITEM_ID.eq(itemId))
            .and(COLLECTION.DELETED_AT.isNull)
            .orderBy(lower(COLLECTION.NAME), COLLECTION.ID)
            .fetch { row ->
                CollectionRef(row.value1()!!, row.value2()!!, row.value3()?.let { SectionRef(it, row.value4()!!) })
            }

    override fun filesInUse(files: Set<UUID>): Set<UUID> =
        if (files.isEmpty()) {
            emptySet()
        } else {
            dsl
                .selectDistinct(IMAGE_ITEM.FILE_ID)
                .from(IMAGE_ITEM)
                .where(IMAGE_ITEM.FILE_ID.`in`(files))
                .fetchSet(IMAGE_ITEM.FILE_ID)
                .filterNotNull()
                .toSet()
        }
}
