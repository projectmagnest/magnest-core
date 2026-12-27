package io.projectmagnest.core.content.application.port

import io.projectmagnest.core.common.paging.Page
import io.projectmagnest.core.common.paging.PageRequest
import io.projectmagnest.core.content.domain.Section
import io.projectmagnest.core.content.domain.SectionName
import io.projectmagnest.core.content.domain.SectionPlacement
import java.time.Instant
import java.util.UUID

/**
 * Sections of collections (`content.section`) and which images are in them (`collection_item.section_id`). The
 * caller has checked that the collection is the user's and outside the trash; every method here only ever touches
 * sections of [collectionId]. Each change also puts the touched sections back in their order (`sort_at`).
 */
interface SectionRepository {
    /** The cards, newest addition (else creation) first (CORE-SEC-1). */
    fun list(
        collectionId: UUID,
        request: PageRequest,
    ): Page<Section>

    fun find(
        collectionId: UUID,
        id: UUID,
    ): Section?

    /** Which of [ids] are sections of the collection. */
    fun existing(
        collectionId: UUID,
        ids: Set<UUID>,
    ): Set<UUID>

    /** Lower-case names of the collection's sections. */
    fun names(collectionId: UUID): Set<String>

    /** Throws `content.section-name-taken` if the collection has a section with that name. */
    fun insert(
        id: UUID,
        collectionId: UUID,
        name: SectionName,
        now: Instant,
    )

    /** Throws `content.section-name-taken` like [insert]; `false` if there is no such section. */
    fun rename(
        collectionId: UUID,
        id: UUID,
        name: SectionName,
    ): Boolean

    /**
     * Moves images of the collection into their sections (all sections exist in it). Images not in the collection
     * are skipped. Answers where the moved images were before. Throws `content.section-not-found` if a section was
     * deleted at the same moment.
     */
    fun place(
        collectionId: UUID,
        placements: List<SectionPlacement>,
    ): List<SectionPlacement>

    /** Puts the sections back in their order after their images changed (`sort_at`). */
    fun refreshOrder(ids: Set<UUID>)
}
