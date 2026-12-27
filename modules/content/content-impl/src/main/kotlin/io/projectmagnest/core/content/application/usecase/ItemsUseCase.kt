package io.projectmagnest.core.content.application.usecase

import io.projectmagnest.core.content.application.port.CollectionRepository
import io.projectmagnest.core.content.application.port.ItemListings
import io.projectmagnest.core.content.application.port.ItemRepository
import io.projectmagnest.core.content.application.port.SectionRepository
import io.projectmagnest.core.content.domain.CollectionNotFoundException
import io.projectmagnest.core.content.domain.CollectionRef
import io.projectmagnest.core.content.domain.Grid
import io.projectmagnest.core.content.domain.ImageItem
import io.projectmagnest.core.content.domain.ItemDescription
import io.projectmagnest.core.content.domain.ItemNotFoundException
import io.projectmagnest.core.content.domain.ItemSelection
import io.projectmagnest.core.content.domain.ItemTitle
import io.projectmagnest.core.content.domain.Neighbours
import io.projectmagnest.core.content.domain.SectionNotFoundException
import io.projectmagnest.core.content.domain.TrashPeriod
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.temporal.ChronoUnit
import java.util.UUID

/** One image for the item view: details, collections, and its neighbours in the grid it was opened from. */
data class ItemDetailResult(
    val image: ImageItem,
    val collections: List<CollectionRef>,
    val neighbours: Neighbours,
)

/**
 * One image of the signed-in user (CORE-ITEM-1 to 5, 7) and moving images to the trash (CORE-LIB-3, 4). An image
 * that does not exist, is in the trash or is someone else's is answered alike (`content.item-not-found`).
 */
open class ItemsUseCase(
    private val items: ItemRepository,
    private val listings: ItemListings,
    private val collections: CollectionRepository,
    private val sections: SectionRepository,
    private val period: TrashPeriod,
    private val clock: Clock,
) {
    @Transactional(readOnly = true)
    open fun get(
        owner: UUID,
        id: UUID,
        grid: Grid?,
    ): ItemDetailResult {
        grid?.let { checkGrid(owner, it) }
        val image = items.findImage(owner, id) ?: throw ItemNotFoundException()
        val neighbours = grid?.let { listings.neighbours(image, it) } ?: Neighbours.NONE
        return ItemDetailResult(image, items.collectionsOf(id), neighbours)
    }

    /** CORE-ITEM-3: both optional, empty means none. */
    @Transactional
    open fun updateDetails(
        owner: UUID,
        id: UUID,
        title: String?,
        description: String?,
    ): ItemDetailResult {
        val cleanTitle = ItemTitle.ofOptional(title)
        val cleanDescription = ItemDescription.ofOptional(description)
        if (!items.updateDetails(owner, id, cleanTitle, cleanDescription, clock.instant().truncatedTo(MICROS))) {
            throw ItemNotFoundException()
        }
        return get(owner, id, null)
    }

    /**
     * Hidden everywhere at once (CORE-ITEM-7, CORE-LIB-4); collections are kept for a later restore. The date of the
     * final deletion is fixed now (CORE-TRASH-6).
     */
    @Transactional
    open fun trash(
        owner: UUID,
        ids: List<UUID>,
    ) {
        items.trash(owner, ItemSelection.of(ids), period.movedAt(clock.instant().truncatedTo(MICROS)))
    }

    /**
     * "Undo" and restoring from the trash (CORE-TRASH-1, 3): back in the library and in their collections outside the
     * trash, exactly where they were.
     */
    @Transactional
    open fun restore(
        owner: UUID,
        ids: List<UUID>,
    ) {
        items.restore(owner, ItemSelection.of(ids))
    }

    /** For the message after moving images to the trash (CORE-TRASH-1, CORE-LIB-4). */
    @Transactional(readOnly = true)
    open fun countInCollections(
        owner: UUID,
        ids: List<UUID>,
    ): Int = items.countInCollections(owner, ItemSelection.of(ids))

    /** The collection or section of [grid] must be the owner's, outside the trash. */
    private fun checkGrid(
        owner: UUID,
        grid: Grid,
    ) {
        val collectionId =
            when (grid) {
                is Grid.InCollection -> grid.collectionId
                is Grid.OutsideSections -> grid.collectionId
                is Grid.InSection -> grid.collectionId
                Grid.Library, Grid.Unsorted -> return
            }
        if (!collections.exists(owner, collectionId)) throw CollectionNotFoundException()
        if (grid is Grid.InSection && sections.existing(collectionId, setOf(grid.sectionId)).isEmpty()) {
            throw SectionNotFoundException()
        }
    }

    private companion object {
        val MICROS: ChronoUnit = ChronoUnit.MICROS
    }
}
