package io.projectmagnest.core.content.application.port

import io.projectmagnest.core.common.paging.Page
import io.projectmagnest.core.common.paging.PageRequest
import io.projectmagnest.core.content.domain.Collection
import io.projectmagnest.core.content.domain.CollectionEntry
import io.projectmagnest.core.content.domain.CollectionName
import io.projectmagnest.core.content.domain.TrashDates
import java.time.Instant
import java.util.UUID

/** Collections of users (`content.collection`, `content.collection_item`). */
interface CollectionRepository {
    /** Throws `content.collection-name-taken` if the owner has a collection with that name outside the trash. */
    fun insert(
        id: UUID,
        owner: UUID,
        name: CollectionName,
        description: String?,
        now: Instant,
    )

    /** The owner's collection outside the trash, with its count and newest images; `null` otherwise. */
    fun find(
        owner: UUID,
        id: UUID,
    ): Collection?

    /** Whether the owner has this collection outside the trash. */
    fun exists(
        owner: UUID,
        id: UUID,
    ): Boolean

    /** Throws `content.collection-name-taken` like [insert]; `false` if there is no such collection. */
    fun update(
        owner: UUID,
        id: UUID,
        name: CollectionName,
        description: String?,
    ): Boolean

    /** `false` if there is no such collection outside the trash. */
    fun trash(
        owner: UUID,
        id: UUID,
        dates: TrashDates,
    ): Boolean

    /** The name of the owner's collection [id] if it is in the trash; `null` otherwise. */
    fun trashedName(
        owner: UUID,
        id: UUID,
    ): String?

    /** Lower-case names of the owner's collections outside the trash. */
    fun liveNames(owner: UUID): Set<String>

    /**
     * Takes the collection out of the trash under [name]. `false` if it is not the owner's or not in the trash;
     * `content.collection-name-taken` if the name was taken at the same moment.
     */
    fun restore(
        owner: UUID,
        id: UUID,
        name: CollectionName,
    ): Boolean

    /** The owner's collections outside the trash, newest addition (else creation) first (CORE-COL-1). */
    fun list(
        owner: UUID,
        request: PageRequest,
    ): Page<Collection>

    /**
     * Puts the owner's images into the collection, each with its time and section ([CollectionEntry.addedAt] is
     * set); images already in it stay as they are. A section that is not (or no longer) one of this collection is
     * left out: the image goes into no section. Returns `false` (and adds nothing) if one of the images is not the
     * owner's or is in the trash.
     */
    fun addItems(
        owner: UUID,
        collectionId: UUID,
        entries: List<CollectionEntry>,
    ): Boolean

    /** Takes the images out of the collection and answers those that were in it, with their times and sections. */
    fun removeItems(
        collectionId: UUID,
        ids: Set<UUID>,
    ): List<CollectionEntry>
}
