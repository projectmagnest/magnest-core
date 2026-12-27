package io.projectmagnest.core.content.application.usecase

import io.projectmagnest.core.common.paging.Page
import io.projectmagnest.core.common.paging.PageRequest
import io.projectmagnest.core.content.application.port.CollectionRepository
import io.projectmagnest.core.content.application.port.CollectionVisibility
import io.projectmagnest.core.content.application.port.ItemListings
import io.projectmagnest.core.content.domain.Collection
import io.projectmagnest.core.content.domain.CollectionDescription
import io.projectmagnest.core.content.domain.CollectionEntry
import io.projectmagnest.core.content.domain.CollectionName
import io.projectmagnest.core.content.domain.CollectionNotFoundException
import io.projectmagnest.core.content.domain.ImageItem
import io.projectmagnest.core.content.domain.ItemNotFoundException
import io.projectmagnest.core.content.domain.ItemSelection
import io.projectmagnest.core.content.domain.TrashPeriod
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID

/** Name and description of a collection as the user typed them. */
data class CollectionCommand(
    val name: String,
    val description: String?,
)

/**
 * A user's collections (CORE-COL-1 to 7) and what is in them (CORE-LIB-4, CORE-ITEM-4). Only the owner sees or
 * changes a collection; any other one is answered as not found.
 */
open class CollectionsUseCase(
    private val collections: CollectionRepository,
    private val listings: ItemListings,
    private val visibility: CollectionVisibility,
    private val period: TrashPeriod,
    private val clock: Clock,
    private val newId: () -> UUID = UUID::randomUUID,
) {
    @Transactional(readOnly = true)
    open fun list(
        owner: UUID,
        request: PageRequest,
    ): Page<Collection> = collections.list(owner, request)

    @Transactional
    open fun create(
        owner: UUID,
        command: CollectionCommand,
    ): Collection {
        val id = newId()
        val name = CollectionName.of(command.name)
        collections.insert(id, owner, name, CollectionDescription.ofOptional(command.description), now())
        return get(owner, id)
    }

    @Transactional(readOnly = true)
    open fun get(
        owner: UUID,
        id: UUID,
    ): Collection = collections.find(owner, id) ?: throw CollectionNotFoundException()

    @Transactional
    open fun update(
        owner: UUID,
        id: UUID,
        command: CollectionCommand,
    ): Collection {
        val name = CollectionName.of(command.name)
        val description = CollectionDescription.ofOptional(command.description)
        if (!collections.update(owner, id, name, description)) throw CollectionNotFoundException()
        return get(owner, id)
    }

    /**
     * CORE-COL-7: the images stay in the library and in their other collections. With [withImages] those in no other
     * collection go to the trash with it, at the same moment (CORE-HID-6).
     */
    @Transactional
    open fun trash(
        owner: UUID,
        id: UUID,
        withImages: Boolean = false,
    ) {
        val dates = period.movedAt(now())
        if (!collections.exists(owner, id)) throw CollectionNotFoundException()
        if (withImages) visibility.trashImagesOnlyIn(owner, id, dates)
        if (!collections.trash(owner, id, dates)) throw CollectionNotFoundException()
    }

    /**
     * "Undo" and restoring from the trash (CORE-TRASH-1, 3): back with its images (those deleted forever are gone),
     * under a numbered name if its name was taken meanwhile, hidden if it was (CORE-HID-6). With [withImages] the
     * images that went to the trash with it come back too.
     */
    @Transactional
    open fun restore(
        owner: UUID,
        id: UUID,
        withImages: Boolean = false,
    ): Collection {
        val name = collections.trashedName(owner, id) ?: throw CollectionNotFoundException()
        if (withImages) visibility.restoreImagesTrashedWith(owner, id)
        val free = CollectionName.of(name).firstFree(collections.liveNames(owner))
        if (!collections.restore(owner, id, free)) throw CollectionNotFoundException()
        return get(owner, id)
    }

    /** CORE-COL-4: every image; with [outsideSections] only those in no section (CORE-SEC-2). */
    @Transactional(readOnly = true)
    open fun items(
        owner: UUID,
        id: UUID,
        request: PageRequest,
        outsideSections: Boolean = false,
    ): Page<ImageItem> {
        if (!collections.exists(owner, id)) throw CollectionNotFoundException()
        return if (outsideSections) listings.outsideSections(id, request) else listings.collection(id, request)
    }

    /**
     * Adds images; an [CollectionEntry.addedAt] puts one back at its old place and [CollectionEntry.sectionId] into its
     * old section ("Undo", CORE-COL-6), the time never in the future, a section that is gone ignored. Images already
     * in the collection keep their place and section.
     */
    @Transactional
    open fun add(
        owner: UUID,
        id: UUID,
        entries: List<CollectionEntry>,
    ) {
        val now = now()
        val chosen = ItemSelection.of(entries.map { it.itemId })
        if (!collections.exists(owner, id)) throw CollectionNotFoundException()
        val byItem = entries.associateBy { it.itemId }
        val resolved =
            chosen.map { itemId ->
                val entry = byItem.getValue(itemId)
                CollectionEntry(
                    itemId,
                    minOf(entry.addedAt?.truncatedTo(ChronoUnit.MICROS) ?: now, now),
                    entry.sectionId,
                )
            }
        if (!collections.addItems(owner, id, resolved)) throw ItemNotFoundException()
    }

    /** CORE-COL-6: answers the images that were in the collection with their times and sections, for "Undo". */
    @Transactional
    open fun remove(
        owner: UUID,
        id: UUID,
        itemIds: List<UUID>,
    ): List<CollectionEntry> {
        val chosen = ItemSelection.of(itemIds)
        if (!collections.exists(owner, id)) throw CollectionNotFoundException()
        return collections.removeItems(id, chosen)
    }

    private fun now(): Instant = clock.instant().truncatedTo(ChronoUnit.MICROS)
}
