package io.projectmagnest.core.content.adapter.outbound.persistence

import io.projectmagnest.core.common.paging.Page
import io.projectmagnest.core.common.paging.PageRequest
import io.projectmagnest.core.content.adapter.outbound.persistence.jooq.tables.references.COLLECTION_ITEM
import io.projectmagnest.core.content.adapter.outbound.persistence.jooq.tables.references.SECTION
import io.projectmagnest.core.content.application.port.SectionRepository
import io.projectmagnest.core.content.domain.Section
import io.projectmagnest.core.content.domain.SectionName
import io.projectmagnest.core.content.domain.SectionNameTakenException
import io.projectmagnest.core.content.domain.SectionNotFoundException
import io.projectmagnest.core.content.domain.SectionPlacement
import io.projectmagnest.core.persistence.KeysetListing
import io.projectmagnest.core.persistence.SortKey
import org.jooq.DSLContext
import org.jooq.impl.DSL.field
import org.jooq.impl.DSL.greatest
import org.jooq.impl.DSL.lower
import org.jooq.impl.DSL.max
import org.jooq.impl.DSL.select
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.dao.DuplicateKeyException
import org.springframework.stereotype.Repository
import java.time.Instant
import java.util.UUID

/**
 * Sections in `content.section` and their images in `collection_item.section_id` (index
 * `collection_item_section_idx`). Cards are completed by [SectionDetailsReader], never with a query per card.
 */
@Repository
class JooqSectionRepository(
    private val dsl: DSLContext,
) : SectionRepository {
    private val details = SectionDetailsReader(dsl)

    /** Newest addition (else creation) first; index `section_list_idx`. */
    private val sections =
        KeysetListing(
            "sections",
            SortKey.timestamp("sort-at", SECTION.SORT_AT).desc(),
            SortKey.uuid("id", SECTION.ID).desc(),
        )

    override fun list(
        collectionId: UUID,
        request: PageRequest,
    ): Page<Section> {
        val page =
            sections.fetch(request, mapOf("collection" to collectionId.toString())) { keyColumns ->
                dsl
                    .select(SECTION.fields().toList() + keyColumns)
                    .from(SECTION)
                    .where(SECTION.COLLECTION_ID.eq(collectionId))
            }
        return Page(details.complete(collectionId, page.items.map { it.into(SECTION) }), page.next)
    }

    override fun find(
        collectionId: UUID,
        id: UUID,
    ): Section? =
        dsl
            .selectFrom(SECTION)
            .where(SECTION.ID.eq(id))
            .and(SECTION.COLLECTION_ID.eq(collectionId))
            .fetchOne()
            ?.let { details.complete(collectionId, listOf(it)).first() }

    override fun existing(
        collectionId: UUID,
        ids: Set<UUID>,
    ): Set<UUID> =
        if (ids.isEmpty()) {
            emptySet()
        } else {
            dsl
                .select(SECTION.ID)
                .from(SECTION)
                .where(SECTION.COLLECTION_ID.eq(collectionId))
                .and(SECTION.ID.`in`(ids))
                .fetchSet(SECTION.ID)
                .filterNotNull()
                .toSet()
        }

    override fun names(collectionId: UUID): Set<String> =
        dsl
            .select(lower(SECTION.NAME))
            .from(SECTION)
            .where(SECTION.COLLECTION_ID.eq(collectionId))
            .fetchSet(lower(SECTION.NAME))
            .filterNotNull()
            .toSet()

    override fun insert(
        id: UUID,
        collectionId: UUID,
        name: SectionName,
        now: Instant,
    ) {
        sectionNameMustBeFree {
            dsl
                .insertInto(SECTION)
                .set(SECTION.ID, id)
                .set(SECTION.COLLECTION_ID, collectionId)
                .set(SECTION.NAME, name.value)
                .set(SECTION.CREATED_AT, now.utc())
                .set(SECTION.SORT_AT, now.utc())
                .execute()
        }
    }

    override fun rename(
        collectionId: UUID,
        id: UUID,
        name: SectionName,
    ): Boolean =
        sectionNameMustBeFree {
            dsl
                .update(SECTION)
                .set(SECTION.NAME, name.value)
                .where(SECTION.ID.eq(id))
                .and(SECTION.COLLECTION_ID.eq(collectionId))
                .execute() > 0
        }

    override fun place(
        collectionId: UUID,
        placements: List<SectionPlacement>,
    ): List<SectionPlacement> {
        val ids = placements.map { it.itemId }
        val before =
            dsl
                .select(COLLECTION_ITEM.ITEM_ID, COLLECTION_ITEM.SECTION_ID)
                .from(COLLECTION_ITEM)
                .where(COLLECTION_ITEM.COLLECTION_ID.eq(collectionId))
                .and(COLLECTION_ITEM.ITEM_ID.`in`(ids))
                .forUpdate()
                .fetch { SectionPlacement(it.value1()!!, it.value2()) }
        val wanted = placements.associate { it.itemId to it.sectionId }
        val moved = before.filter { wanted.getValue(it.itemId) != it.sectionId }
        try {
            moved.groupBy { wanted.getValue(it.itemId) }.forEach { (sectionId, entries) ->
                dsl
                    .update(COLLECTION_ITEM)
                    .set(COLLECTION_ITEM.SECTION_ID, sectionId)
                    .where(COLLECTION_ITEM.COLLECTION_ID.eq(collectionId))
                    .and(COLLECTION_ITEM.ITEM_ID.`in`(entries.map { it.itemId }))
                    .execute()
            }
        } catch (_: DataIntegrityViolationException) {
            // Foreign key collection_item_section_fk: the section was deleted at the same moment.
            throw SectionNotFoundException()
        }
        refreshOrder((moved.mapNotNull { it.sectionId } + moved.mapNotNull { wanted.getValue(it.itemId) }).toSet())
        return moved
    }

    override fun refreshOrder(ids: Set<UUID>) {
        if (ids.isEmpty()) return
        val newestAddition =
            field(
                select(max(COLLECTION_ITEM.ADDED_AT))
                    .from(COLLECTION_ITEM)
                    .where(COLLECTION_ITEM.COLLECTION_ID.eq(SECTION.COLLECTION_ID))
                    .and(COLLECTION_ITEM.SECTION_ID.eq(SECTION.ID)),
            )
        // greatest() skips NULL: an empty section is ordered by its creation.
        dsl
            .update(SECTION)
            .set(SECTION.SORT_AT, greatest(SECTION.CREATED_AT, newestAddition))
            .where(SECTION.ID.`in`(ids))
            .execute()
    }
}

internal fun <T> sectionNameMustBeFree(write: () -> T): T =
    try {
        write()
    } catch (_: DuplicateKeyException) {
        // Unique index section_name_idx: one name per collection, ignoring case (CORE-SEC-4).
        throw SectionNameTakenException()
    }
