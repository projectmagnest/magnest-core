package io.projectmagnest.core.content.adapter.outbound.persistence

import io.projectmagnest.core.content.adapter.outbound.persistence.jooq.tables.records.SectionRecord
import io.projectmagnest.core.content.adapter.outbound.persistence.jooq.tables.references.COLLECTION_ITEM
import io.projectmagnest.core.content.adapter.outbound.persistence.jooq.tables.references.ITEM
import io.projectmagnest.core.content.adapter.outbound.persistence.jooq.tables.references.SECTION
import io.projectmagnest.core.content.domain.ImageItem
import io.projectmagnest.core.content.domain.Section
import org.jooq.DSLContext
import org.jooq.impl.DSL.count
import org.jooq.impl.DSL.lateral
import java.util.UUID

/** Completes section rows with their image counts and newest images: one query each for a whole page of cards. */
internal class SectionDetailsReader(
    private val dsl: DSLContext,
) {
    /** Adds the image count and the newest image, with one query each for all [rows]. */
    fun complete(
        collectionId: UUID,
        rows: List<SectionRecord>,
    ): List<Section> {
        if (rows.isEmpty()) return emptyList()
        val ids = rows.map { it.id }
        val counts =
            dsl
                .select(COLLECTION_ITEM.SECTION_ID, count())
                .from(COLLECTION_ITEM)
                .join(ITEM)
                .on(ITEM.ID.eq(COLLECTION_ITEM.ITEM_ID))
                .where(COLLECTION_ITEM.COLLECTION_ID.eq(collectionId))
                .and(COLLECTION_ITEM.SECTION_ID.`in`(ids))
                .and(ITEM.DELETED_AT.isNull)
                .groupBy(COLLECTION_ITEM.SECTION_ID)
                .fetchMap({ it.value1()!! }, { it.value2().toLong() })
        val newest = newestImages(collectionId, ids)
        return rows.map { row ->
            Section(
                id = row.id,
                collectionId = row.collectionId,
                name = row.name,
                createdAt = row.createdAt.toInstant(),
                imageCount = counts[row.id] ?: 0,
                newestImage = newest[row.id],
            )
        }
    }

    /** The newest image of each section: one `LATERAL` subquery per section, each read from the section index. */
    private fun newestImages(
        collectionId: UUID,
        ids: List<UUID>,
    ): Map<UUID, ImageItem> {
        val newest =
            dsl
                .select(IMAGE_FIELDS + COLLECTION_ITEM.ADDED_AT)
                .from(COLLECTION_IMAGES)
                .where(COLLECTION_ITEM.COLLECTION_ID.eq(SECTION.COLLECTION_ID))
                .and(COLLECTION_ITEM.SECTION_ID.eq(SECTION.ID))
                .and(ITEM.DELETED_AT.isNull)
                .orderBy(COLLECTION_ITEM.ADDED_AT.desc(), COLLECTION_ITEM.ITEM_ID.desc())
                .limit(1)
                .asTable("newest")
        val sectionId = SECTION.ID.`as`("of_section")
        return dsl
            .select(sectionId, newest.asterisk())
            .from(SECTION)
            .crossJoin(lateral(newest))
            .where(SECTION.COLLECTION_ID.eq(collectionId))
            .and(SECTION.ID.`in`(ids))
            .fetch()
            .associate { it.get(sectionId)!! to it.toImage(withAddedAt = true, from = newest) }
    }
}
