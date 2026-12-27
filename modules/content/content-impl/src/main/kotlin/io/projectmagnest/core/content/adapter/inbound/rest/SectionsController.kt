package io.projectmagnest.core.content.adapter.inbound.rest

import io.projectmagnest.core.common.paging.PageRequest
import io.projectmagnest.core.content.application.usecase.SectionsUseCase
import io.projectmagnest.core.content.domain.SectionPlacement
import io.projectmagnest.core.openapi.content.api.SectionsApi
import io.projectmagnest.core.openapi.content.model.GridImagePage
import io.projectmagnest.core.openapi.content.model.Section
import io.projectmagnest.core.openapi.content.model.SectionDeletion
import io.projectmagnest.core.openapi.content.model.SectionDetails
import io.projectmagnest.core.openapi.content.model.SectionPage
import io.projectmagnest.core.openapi.content.model.SectionPlacements
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.RestController
import java.util.UUID
import io.projectmagnest.core.openapi.content.model.SectionPlacement as ApiSectionPlacement

/** The sections inside the signed-in user's collections (CORE-SEC-1 to 8). */
@RestController
class SectionsController(
    private val sections: SectionsUseCase,
) : SectionsApi {
    override fun listSections(
        collectionId: UUID,
        limit: Int?,
        after: String?,
    ): ResponseEntity<SectionPage> {
        val page = sections.list(currentOwner(), collectionId, PageRequest.of(limit, after))
        return ResponseEntity.ok(SectionPage(items = page.items.map { it.toApi() }, nextCursor = page.next?.value))
    }

    override fun createSection(
        collectionId: UUID,
        sectionDetails: SectionDetails,
    ): ResponseEntity<Section> =
        ResponseEntity
            .status(HttpStatus.CREATED)
            .body(sections.create(currentOwner(), collectionId, sectionDetails.name).toApi())

    override fun getSection(
        collectionId: UUID,
        sectionId: UUID,
    ): ResponseEntity<Section> = ResponseEntity.ok(sections.get(currentOwner(), collectionId, sectionId).toApi())

    override fun renameSection(
        collectionId: UUID,
        sectionId: UUID,
        sectionDetails: SectionDetails,
    ): ResponseEntity<Section> =
        ResponseEntity.ok(sections.rename(currentOwner(), collectionId, sectionId, sectionDetails.name).toApi())

    override fun deleteSection(
        collectionId: UUID,
        sectionId: UUID,
    ): ResponseEntity<SectionDeletion> =
        ResponseEntity.ok(SectionDeletion(sections.delete(currentOwner(), collectionId, sectionId)))

    override fun restoreSection(
        collectionId: UUID,
        sectionId: UUID,
    ): ResponseEntity<Section> = ResponseEntity.ok(sections.restore(currentOwner(), collectionId, sectionId).toApi())

    override fun listSectionItems(
        collectionId: UUID,
        sectionId: UUID,
        limit: Int?,
        after: String?,
    ): ResponseEntity<GridImagePage> =
        ResponseEntity.ok(
            sections.items(currentOwner(), collectionId, sectionId, PageRequest.of(limit, after)).toApi(),
        )

    override fun moveToSections(
        collectionId: UUID,
        sectionPlacements: SectionPlacements,
    ): ResponseEntity<SectionPlacements> {
        val placements = sectionPlacements.items.map { SectionPlacement(it.itemId, it.sectionId) }
        val before = sections.move(currentOwner(), collectionId, placements)
        return ResponseEntity.ok(SectionPlacements(before.map { ApiSectionPlacement(it.itemId, it.sectionId) }))
    }
}
