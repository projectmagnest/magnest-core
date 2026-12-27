package io.projectmagnest.core.content.application.port

import io.projectmagnest.core.content.domain.CollectionRef
import io.projectmagnest.core.content.domain.Duplicate
import io.projectmagnest.core.content.domain.ImageItem
import io.projectmagnest.core.content.domain.NewImage
import io.projectmagnest.core.content.domain.TrashDates
import java.time.Instant
import java.util.UUID

/** Items of users and their stored files (`content.item`, `content.image_item`). */
interface ItemRepository {
    /**
     * Records [image] and, when [collectionId] is given, puts it into that collection of the same owner, and into
     * its section [sectionId] if given, all or nothing. Returns `false` (and records nothing) if that collection
     * does not exist, is in the trash or belongs to someone else; throws `content.section-not-found` if the section
     * is not one of that collection.
     */
    fun insertImage(
        image: NewImage,
        collectionId: UUID?,
        sectionId: UUID? = null,
    ): Boolean

    /** The owner's image [id], `null` if it does not exist, is in the trash or belongs to someone else. */
    fun findImage(
        owner: UUID,
        id: UUID,
    ): ImageItem?

    /** The owner's newest image outside the trash that has one of the stored [files] (CORE-IMG-7). */
    fun findDuplicate(
        owner: UUID,
        files: Set<UUID>,
    ): Duplicate?

    /** Sets title and description of the owner's image; `false` if there is no such image. */
    fun updateDetails(
        owner: UUID,
        id: UUID,
        title: String?,
        description: String?,
        now: Instant,
    ): Boolean

    /** Moves the owner's images among [ids] to the trash; others and those already there are left alone. */
    fun trash(
        owner: UUID,
        ids: Set<UUID>,
        dates: TrashDates,
    )

    /** Takes the owner's images among [ids] out of the trash (both dates cleared); others are left alone. */
    fun restore(
        owner: UUID,
        ids: Set<UUID>,
    )

    /** How many of the owner's [ids] are in at least one collection outside the trash. */
    fun countInCollections(
        owner: UUID,
        ids: Set<UUID>,
    ): Int

    /** The collections outside the trash that hold the item, by name, each with the item's section there. */
    fun collectionsOf(itemId: UUID): List<CollectionRef>

    /** Which of the stored [files] any item points to, items in the trash included. */
    fun filesInUse(files: Set<UUID>): Set<UUID>
}
