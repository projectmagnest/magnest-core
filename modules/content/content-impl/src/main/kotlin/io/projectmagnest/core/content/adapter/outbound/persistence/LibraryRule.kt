package io.projectmagnest.core.content.adapter.outbound.persistence

import io.projectmagnest.core.content.adapter.outbound.persistence.jooq.tables.references.COLLECTION
import io.projectmagnest.core.content.adapter.outbound.persistence.jooq.tables.references.COLLECTION_ITEM
import io.projectmagnest.core.content.adapter.outbound.persistence.jooq.tables.references.ITEM
import org.jooq.Condition
import org.jooq.Field
import org.jooq.impl.DSL.exists
import org.jooq.impl.DSL.field
import org.jooq.impl.DSL.notExists
import org.jooq.impl.DSL.select
import org.jooq.impl.DSL.selectOne
import org.jooq.impl.DSL.`when`
import java.util.UUID

/**
 * The one rule which images the library shows (CORE-HID-4): an image is hidden when it is in at least one collection
 * outside the trash and every such collection is hidden. Collections in the trash count neither way. The library's
 * list, its count, its previous/next and position, the duplicate link and the counts of hiding all use it; search
 * and similar images must use it too. See `modules/content/docs/hidden-collections.md`.
 */
object LibraryRule {
    private val hiddenOfOwner = COLLECTION.`as`("hidden_of_owner")
    private val ownRow = COLLECTION_ITEM.`as`("rule_row")
    private val ownCollection = COLLECTION.`as`("rule_collection")

    /**
     * [ITEM] (in the query this condition is used in) is shown in [owner]'s library. An owner without a hidden
     * collection is answered by one probe of `collection_hidden_idx`, once per query (most owners); otherwise each
     * candidate image probes `collection_item_item_idx` and the collections' primary key.
     */
    fun shownInLibrary(owner: UUID): Condition =
        notExists(
            selectOne()
                .from(hiddenOfOwner)
                .where(hiddenOfOwner.OWNER_ID.eq(owner))
                .and(hiddenOfOwner.HIDDEN_AT.isNotNull)
                .and(hiddenOfOwner.DELETED_AT.isNull),
        ).or(notExists(rowsOf(owner).and(ownCollection.HIDDEN_AT.isNotNull)))
            .or(exists(rowsOf(owner).and(ownCollection.HIDDEN_AT.isNull)))

    /**
     * For the duplicate link (CORE-HID-5): when [ITEM] is hidden from [owner]'s library, the collection it was added
     * to last (all its collections outside the trash are hidden then); `null` when it is shown.
     */
    fun hiddenIn(owner: UUID): Field<UUID?> =
        `when`(
            shownInLibrary(owner).not(),
            field(
                select(ownRow.COLLECTION_ID)
                    .from(ownRow)
                    .join(ownCollection)
                    .on(ownCollection.ID.eq(ownRow.COLLECTION_ID))
                    .where(ownRow.ITEM_ID.eq(ITEM.ID))
                    .and(ownCollection.OWNER_ID.eq(owner))
                    .and(ownCollection.DELETED_AT.isNull)
                    .orderBy(ownRow.ADDED_AT.desc(), ownRow.COLLECTION_ID.desc())
                    .limit(1),
            ),
        ).`as`("hidden_in")

    /**
     * The rows of [ITEM] in collections outside the trash. An item is only ever in its owner's collections; naming
     * the owner lets Postgres read only that owner's collections (and their rows by `collection_item_order_idx`) when
     * it hashes the subquery once per query instead of probing it per image.
     */
    private fun rowsOf(owner: UUID) =
        selectOne()
            .from(ownRow)
            .join(ownCollection)
            .on(ownCollection.ID.eq(ownRow.COLLECTION_ID))
            .where(ownRow.ITEM_ID.eq(ITEM.ID))
            .and(ownCollection.OWNER_ID.eq(owner))
            .and(ownCollection.DELETED_AT.isNull)
}
