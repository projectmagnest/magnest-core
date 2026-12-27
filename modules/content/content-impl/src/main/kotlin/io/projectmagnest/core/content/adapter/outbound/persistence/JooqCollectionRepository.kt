package io.projectmagnest.core.content.adapter.outbound.persistence

import io.projectmagnest.core.common.paging.Page
import io.projectmagnest.core.common.paging.PageRequest
import io.projectmagnest.core.content.adapter.outbound.persistence.jooq.tables.references.COLLECTION
import io.projectmagnest.core.content.adapter.outbound.persistence.jooq.tables.references.COLLECTION_ITEM
import io.projectmagnest.core.content.adapter.outbound.persistence.jooq.tables.references.ITEM
import io.projectmagnest.core.content.adapter.outbound.persistence.jooq.tables.references.SECTION
import io.projectmagnest.core.content.application.port.CollectionRepository
import io.projectmagnest.core.content.domain.Collection
import io.projectmagnest.core.content.domain.CollectionEntry
import io.projectmagnest.core.content.domain.CollectionName
import io.projectmagnest.core.content.domain.CollectionNameTakenException
import io.projectmagnest.core.content.domain.TrashDates
import io.projectmagnest.core.persistence.KeysetListing
import io.projectmagnest.core.persistence.SortKey
import org.jooq.Condition
import org.jooq.DSLContext
import org.jooq.Field
import org.jooq.impl.DSL.field
import org.jooq.impl.DSL.greatest
import org.jooq.impl.DSL.lower
import org.jooq.impl.DSL.select
import org.jooq.impl.DSL.`val`
import org.springframework.dao.DuplicateKeyException
import org.springframework.stereotype.Repository
import java.time.Instant
import java.util.UUID

/** Collections in `content.collection` and what they hold in `content.collection_item`. */
@Repository
class JooqCollectionRepository(
    private val dsl: DSLContext,
) : CollectionRepository {
    private val details = CollectionDetailsReader(dsl)
    private val sections = JooqSectionRepository(dsl)

    /** Newest addition (else creation) first; index `collection_list_idx`. */
    private val collections =
        KeysetListing(
            "collections",
            SortKey.timestamp("sort-at", COLLECTION.SORT_AT).desc(),
            SortKey.uuid("id", COLLECTION.ID).desc(),
        )

    override fun insert(
        id: UUID,
        owner: UUID,
        name: CollectionName,
        description: String?,
        now: Instant,
    ) {
        nameMustBeFree {
            dsl
                .insertInto(COLLECTION)
                .set(COLLECTION.ID, id)
                .set(COLLECTION.OWNER_ID, owner)
                .set(COLLECTION.NAME, name.value)
                .set(COLLECTION.DESCRIPTION, description)
                .set(COLLECTION.CREATED_AT, now.utc())
                .set(COLLECTION.SORT_AT, now.utc())
                .execute()
        }
    }

    override fun find(
        owner: UUID,
        id: UUID,
    ): Collection? =
        dsl
            .selectFrom(COLLECTION)
            .where(live(owner, id))
            .fetchOne()
            ?.let { details.complete(listOf(it)).first() }

    override fun exists(
        owner: UUID,
        id: UUID,
    ): Boolean = dsl.fetchExists(COLLECTION, live(owner, id))

    override fun update(
        owner: UUID,
        id: UUID,
        name: CollectionName,
        description: String?,
    ): Boolean =
        nameMustBeFree {
            dsl
                .update(COLLECTION)
                .set(COLLECTION.NAME, name.value)
                .set(COLLECTION.DESCRIPTION, description)
                .where(live(owner, id))
                .execute() > 0
        }

    override fun trash(
        owner: UUID,
        id: UUID,
        dates: TrashDates,
    ): Boolean =
        dsl
            .update(COLLECTION)
            .set(COLLECTION.DELETED_AT, dates.deletedAt.utc())
            .set(COLLECTION.PURGE_AT, dates.purgeAt.utc())
            .where(live(owner, id))
            .execute() > 0

    override fun trashedName(
        owner: UUID,
        id: UUID,
    ): String? =
        dsl
            .select(COLLECTION.NAME)
            .from(COLLECTION)
            .where(COLLECTION.ID.eq(id))
            .and(COLLECTION.OWNER_ID.eq(owner))
            .and(COLLECTION.DELETED_AT.isNotNull)
            .fetchOne(COLLECTION.NAME)

    override fun liveNames(owner: UUID): Set<String> =
        dsl
            .select(lower(COLLECTION.NAME))
            .from(COLLECTION)
            .where(COLLECTION.OWNER_ID.eq(owner))
            .and(COLLECTION.DELETED_AT.isNull)
            .fetchSet(lower(COLLECTION.NAME))
            .filterNotNull()
            .toSet()

    override fun restore(
        owner: UUID,
        id: UUID,
        name: CollectionName,
    ): Boolean =
        nameMustBeFree {
            dsl
                .update(COLLECTION)
                .set(COLLECTION.NAME, name.value)
                .setNull(COLLECTION.DELETED_AT)
                .setNull(COLLECTION.PURGE_AT)
                .where(COLLECTION.ID.eq(id))
                .and(COLLECTION.OWNER_ID.eq(owner))
                .and(COLLECTION.DELETED_AT.isNotNull)
                .execute() > 0
        }

    override fun list(
        owner: UUID,
        request: PageRequest,
    ): Page<Collection> {
        val page =
            collections.fetch(request, mapOf("owner" to owner.toString())) { keyColumns ->
                dsl
                    .select(COLLECTION.fields().toList() + keyColumns)
                    .from(COLLECTION)
                    .where(COLLECTION.OWNER_ID.eq(owner))
                    .and(COLLECTION.DELETED_AT.isNull)
            }
        return Page(details.complete(page.items.map { it.into(COLLECTION) }), page.next)
    }

    override fun addItems(
        owner: UUID,
        collectionId: UUID,
        entries: List<CollectionEntry>,
    ): Boolean {
        val found =
            dsl.fetchCount(
                ITEM,
                ITEM.ID
                    .`in`(entries.map { it.itemId })
                    .and(ITEM.OWNER_ID.eq(owner))
                    .and(ITEM.DELETED_AT.isNull),
            )
        if (found == entries.size) {
            val insert =
                dsl.insertInto(
                    COLLECTION_ITEM,
                    COLLECTION_ITEM.COLLECTION_ID,
                    COLLECTION_ITEM.ITEM_ID,
                    COLLECTION_ITEM.ADDED_AT,
                    COLLECTION_ITEM.SECTION_ID,
                )
            entries.forEach {
                insert.values(
                    `val`(collectionId),
                    `val`(it.itemId),
                    `val`(it.addedAt!!.utc()),
                    sectionOf(collectionId, it.sectionId),
                )
            }
            val added = insert.onConflictDoNothing().returning(COLLECTION_ITEM.SECTION_ID).fetch()
            if (added.isNotEmpty()) {
                dsl
                    .update(COLLECTION)
                    .set(COLLECTION.SORT_AT, greatest(COLLECTION.SORT_AT, `val`(entries.maxOf { it.addedAt!! }.utc())))
                    .where(COLLECTION.ID.eq(collectionId))
                    .execute()
                sections.refreshOrder(added.mapNotNull { it.sectionId }.toSet())
            }
        }
        return found == entries.size
    }

    override fun removeItems(
        collectionId: UUID,
        ids: Set<UUID>,
    ): List<CollectionEntry> {
        val removed =
            dsl
                .deleteFrom(COLLECTION_ITEM)
                .where(COLLECTION_ITEM.COLLECTION_ID.eq(collectionId))
                .and(COLLECTION_ITEM.ITEM_ID.`in`(ids))
                .returning(COLLECTION_ITEM.ITEM_ID, COLLECTION_ITEM.ADDED_AT, COLLECTION_ITEM.SECTION_ID)
                .fetch {
                    CollectionEntry(
                        it.get(COLLECTION_ITEM.ITEM_ID)!!,
                        it.get(COLLECTION_ITEM.ADDED_AT)!!.toInstant(),
                        it.get(COLLECTION_ITEM.SECTION_ID),
                    )
                }
        sections.refreshOrder(removed.mapNotNull { it.sectionId }.toSet())
        return removed
    }
}

/** [sectionId] if it is a section of [collectionId] at the moment of the write, else no section. */
internal fun sectionOf(
    collectionId: UUID,
    sectionId: UUID?,
): Field<UUID?> =
    if (sectionId == null) {
        `val`(null, COLLECTION_ITEM.SECTION_ID)
    } else {
        field(
            select(SECTION.ID)
                .from(SECTION)
                .where(SECTION.ID.eq(sectionId))
                .and(SECTION.COLLECTION_ID.eq(collectionId)),
        )
    }

private fun <T> nameMustBeFree(write: () -> T): T =
    try {
        write()
    } catch (_: DuplicateKeyException) {
        // Unique index collection_name_idx: one name per user, ignoring case and the trash (CORE-COL-3).
        throw CollectionNameTakenException()
    }

private fun live(
    owner: UUID,
    id: UUID,
): Condition =
    COLLECTION.ID
        .eq(id)
        .and(COLLECTION.OWNER_ID.eq(owner))
        .and(COLLECTION.DELETED_AT.isNull)
