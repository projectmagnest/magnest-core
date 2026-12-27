package io.projectmagnest.core.content.application.usecase

import io.projectmagnest.core.common.paging.Page
import io.projectmagnest.core.common.paging.PageRequest
import io.projectmagnest.core.content.application.port.CollectionRepository
import io.projectmagnest.core.content.application.port.DeletedSectionRepository
import io.projectmagnest.core.content.application.port.ItemListings
import io.projectmagnest.core.content.application.port.SectionRepository
import io.projectmagnest.core.content.domain.CollectionNotFoundException
import io.projectmagnest.core.content.domain.ImageItem
import io.projectmagnest.core.content.domain.ItemSelection
import io.projectmagnest.core.content.domain.Section
import io.projectmagnest.core.content.domain.SectionName
import io.projectmagnest.core.content.domain.SectionNotFoundException
import io.projectmagnest.core.content.domain.SectionPlacement
import io.projectmagnest.core.content.domain.SectionUndo
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID

/**
 * The sections inside a user's collections (CORE-SEC-1 to 8). Only the owner of the collection sees or changes them;
 * a collection that is someone else's or in the trash is answered as not found, and so is a section of another
 * collection. Sorting images into sections never touches the order of the collections list.
 */
open class SectionsUseCase(
    private val collections: CollectionRepository,
    private val sections: SectionRepository,
    private val deletedSections: DeletedSectionRepository,
    private val listings: ItemListings,
    private val clock: Clock,
    private val newId: () -> UUID = UUID::randomUUID,
) {
    @Transactional(readOnly = true)
    open fun list(
        owner: UUID,
        collectionId: UUID,
        request: PageRequest,
    ): Page<Section> {
        checkCollection(owner, collectionId)
        return sections.list(collectionId, request)
    }

    @Transactional(readOnly = true)
    open fun get(
        owner: UUID,
        collectionId: UUID,
        id: UUID,
    ): Section {
        checkCollection(owner, collectionId)
        return sections.find(collectionId, id) ?: throw SectionNotFoundException()
    }

    /** CORE-SEC-4: a new, empty section. */
    @Transactional
    open fun create(
        owner: UUID,
        collectionId: UUID,
        name: String,
    ): Section {
        val clean = SectionName.of(name)
        checkCollection(owner, collectionId)
        val id = newId()
        sections.insert(id, collectionId, clean, now())
        return get(owner, collectionId, id)
    }

    /** CORE-SEC-7. */
    @Transactional
    open fun rename(
        owner: UUID,
        collectionId: UUID,
        id: UUID,
        name: String,
    ): Section {
        val clean = SectionName.of(name)
        checkCollection(owner, collectionId)
        if (!sections.rename(collectionId, id, clean)) throw SectionNotFoundException()
        return get(owner, collectionId, id)
    }

    /** CORE-SEC-8: the images stay in the collection, in no section; answers how many, for the message. */
    @Transactional
    open fun delete(
        owner: UUID,
        collectionId: UUID,
        id: UUID,
    ): Long {
        checkCollection(owner, collectionId)
        return deletedSections.delete(collectionId, id, now()) ?: throw SectionNotFoundException()
    }

    /**
     * "Undo" of [delete] within [SectionUndo.KEPT]: back with the same id, under a numbered name if its name was
     * taken meanwhile, with its images that are still in the collection and in no section.
     */
    @Transactional
    open fun restore(
        owner: UUID,
        collectionId: UUID,
        id: UUID,
    ): Section {
        checkCollection(owner, collectionId)
        val after = SectionUndo.expiredAt(now())
        val deleted = deletedSections.deleted(collectionId, id, after) ?: throw SectionNotFoundException()
        val name = SectionName.of(deleted.name).firstFree(sections.names(collectionId))
        if (!deletedSections.restore(collectionId, id, name, after)) throw SectionNotFoundException()
        return get(owner, collectionId, id)
    }

    /** CORE-SEC-3. */
    @Transactional(readOnly = true)
    open fun items(
        owner: UUID,
        collectionId: UUID,
        id: UUID,
        request: PageRequest,
    ): Page<ImageItem> {
        checkSection(owner, collectionId, id)
        return listings.section(collectionId, id, request)
    }

    /**
     * CORE-SEC-5, 6: each image into its section, or into none; images not in the collection are skipped. Answers
     * where the moved images were before, for "Undo". The last placement of an image counts if it is named twice.
     */
    @Transactional
    open fun move(
        owner: UUID,
        collectionId: UUID,
        placements: List<SectionPlacement>,
    ): List<SectionPlacement> {
        val chosen = placements.associate { it.itemId to it.sectionId }
        ItemSelection.of(chosen.keys)
        checkCollection(owner, collectionId)
        val named = chosen.values.filterNotNull().toSet()
        if (sections.existing(collectionId, named) != named) throw SectionNotFoundException()
        return sections.place(collectionId, chosen.map { (itemId, sectionId) -> SectionPlacement(itemId, sectionId) })
    }

    /** Throws `content.section-not-found` unless [id] is a section of the owner's collection outside the trash. */
    @Transactional(readOnly = true)
    open fun checkSection(
        owner: UUID,
        collectionId: UUID,
        id: UUID,
    ) {
        checkCollection(owner, collectionId)
        if (sections.existing(collectionId, setOf(id)).isEmpty()) throw SectionNotFoundException()
    }

    private fun checkCollection(
        owner: UUID,
        collectionId: UUID,
    ) {
        if (!collections.exists(owner, collectionId)) throw CollectionNotFoundException()
    }

    private fun now(): Instant = clock.instant().truncatedTo(ChronoUnit.MICROS)
}
