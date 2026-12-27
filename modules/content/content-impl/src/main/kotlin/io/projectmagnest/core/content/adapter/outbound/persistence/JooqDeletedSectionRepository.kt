package io.projectmagnest.core.content.adapter.outbound.persistence

import io.projectmagnest.core.content.adapter.outbound.persistence.jooq.tables.references.COLLECTION_ITEM
import io.projectmagnest.core.content.adapter.outbound.persistence.jooq.tables.references.DELETED_SECTION
import io.projectmagnest.core.content.adapter.outbound.persistence.jooq.tables.references.DELETED_SECTION_ITEM
import io.projectmagnest.core.content.adapter.outbound.persistence.jooq.tables.references.ITEM
import io.projectmagnest.core.content.adapter.outbound.persistence.jooq.tables.references.SECTION
import io.projectmagnest.core.content.application.port.DeletedSectionRepository
import io.projectmagnest.core.content.domain.DeletedSection
import io.projectmagnest.core.content.domain.SectionName
import org.jooq.DSLContext
import org.jooq.impl.DSL.select
import org.jooq.impl.DSL.value
import org.springframework.stereotype.Repository
import java.time.Instant
import java.util.UUID

/**
 * Deleted sections kept for "Undo" in `content.deleted_section` and `content.deleted_section_item` (CORE-SEC-8). The
 * section row itself is deleted, and the foreign key puts its images in no section; putting it back inserts it again
 * with the same id.
 */
@Repository
class JooqDeletedSectionRepository(
    private val dsl: DSLContext,
) : DeletedSectionRepository {
    private val sections = JooqSectionRepository(dsl)

    override fun delete(
        collectionId: UUID,
        id: UUID,
        now: Instant,
    ): Long? {
        val section =
            dsl
                .selectFrom(SECTION)
                .where(SECTION.ID.eq(id))
                .and(SECTION.COLLECTION_ID.eq(collectionId))
                .forUpdate()
                .fetchOne() ?: return null
        dsl.deleteFrom(DELETED_SECTION).where(DELETED_SECTION.ID.eq(id)).execute()
        dsl
            .insertInto(DELETED_SECTION)
            .set(DELETED_SECTION.ID, id)
            .set(DELETED_SECTION.COLLECTION_ID, collectionId)
            .set(DELETED_SECTION.NAME, section.name)
            .set(DELETED_SECTION.CREATED_AT, section.createdAt)
            .set(DELETED_SECTION.DELETED_AT, now.utc())
            .execute()
        dsl
            .insertInto(DELETED_SECTION_ITEM, DELETED_SECTION_ITEM.SECTION_ID, DELETED_SECTION_ITEM.ITEM_ID)
            .select(
                select(value(id), COLLECTION_ITEM.ITEM_ID)
                    .from(COLLECTION_ITEM)
                    .where(COLLECTION_ITEM.COLLECTION_ID.eq(collectionId))
                    .and(COLLECTION_ITEM.SECTION_ID.eq(id)),
            ).execute()
        val movedBack =
            dsl.fetchCount(
                dsl
                    .selectOne()
                    .from(COLLECTION_ITEM)
                    .join(ITEM)
                    .on(ITEM.ID.eq(COLLECTION_ITEM.ITEM_ID))
                    .where(COLLECTION_ITEM.COLLECTION_ID.eq(collectionId))
                    .and(COLLECTION_ITEM.SECTION_ID.eq(id))
                    .and(ITEM.DELETED_AT.isNull),
            )
        // The foreign key clears section_id on its rows; the rows themselves stay.
        dsl.deleteFrom(SECTION).where(SECTION.ID.eq(id)).execute()
        return movedBack.toLong()
    }

    override fun deleted(
        collectionId: UUID,
        id: UUID,
        after: Instant,
    ): DeletedSection? =
        dsl
            .select(DELETED_SECTION.ID, DELETED_SECTION.NAME)
            .from(DELETED_SECTION)
            .where(DELETED_SECTION.ID.eq(id))
            .and(DELETED_SECTION.COLLECTION_ID.eq(collectionId))
            .and(DELETED_SECTION.DELETED_AT.gt(after.utc()))
            .fetchOne { DeletedSection(it.value1()!!, it.value2()!!) }

    override fun restore(
        collectionId: UUID,
        id: UUID,
        name: SectionName,
        after: Instant,
    ): Boolean {
        val deleted =
            dsl
                .selectFrom(DELETED_SECTION)
                .where(DELETED_SECTION.ID.eq(id))
                .and(DELETED_SECTION.COLLECTION_ID.eq(collectionId))
                .and(DELETED_SECTION.DELETED_AT.gt(after.utc()))
                .forUpdate()
                .fetchOne() ?: return false
        sectionNameMustBeFree {
            dsl
                .insertInto(SECTION)
                .set(SECTION.ID, id)
                .set(SECTION.COLLECTION_ID, collectionId)
                .set(SECTION.NAME, name.value)
                .set(SECTION.CREATED_AT, deleted.createdAt)
                .set(SECTION.SORT_AT, deleted.createdAt)
                .execute()
        }
        // Only images still in the collection and in no section: one moved elsewhere meanwhile stays there.
        dsl
            .update(COLLECTION_ITEM)
            .set(COLLECTION_ITEM.SECTION_ID, id)
            .where(COLLECTION_ITEM.COLLECTION_ID.eq(collectionId))
            .and(COLLECTION_ITEM.SECTION_ID.isNull)
            .and(
                COLLECTION_ITEM.ITEM_ID.`in`(
                    select(DELETED_SECTION_ITEM.ITEM_ID)
                        .from(DELETED_SECTION_ITEM)
                        .where(DELETED_SECTION_ITEM.SECTION_ID.eq(id)),
                ),
            ).execute()
        dsl.deleteFrom(DELETED_SECTION).where(DELETED_SECTION.ID.eq(id)).execute()
        sections.refreshOrder(setOf(id))
        return true
    }

    override fun forgetDeletedUntil(time: Instant): Int =
        dsl.deleteFrom(DELETED_SECTION).where(DELETED_SECTION.DELETED_AT.le(time.utc())).execute()
}
