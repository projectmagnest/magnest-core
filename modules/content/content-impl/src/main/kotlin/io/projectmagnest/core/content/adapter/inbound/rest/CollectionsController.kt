package io.projectmagnest.core.content.adapter.inbound.rest

import io.projectmagnest.core.common.paging.PageRequest
import io.projectmagnest.core.content.application.usecase.CollectionCommand
import io.projectmagnest.core.content.application.usecase.CollectionsUseCase
import io.projectmagnest.core.content.application.usecase.ListCollectionNamesUseCase
import io.projectmagnest.core.content.domain.CollectionEntry
import io.projectmagnest.core.openapi.content.api.CollectionsApi
import io.projectmagnest.core.openapi.content.model.CollectionAddition
import io.projectmagnest.core.openapi.content.model.CollectionAdditions
import io.projectmagnest.core.openapi.content.model.CollectionDetails
import io.projectmagnest.core.openapi.content.model.CollectionPage
import io.projectmagnest.core.openapi.content.model.CollectionRemovals
import io.projectmagnest.core.openapi.content.model.GridImagePage
import io.projectmagnest.core.openapi.content.model.ItemIds
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.RestController
import java.util.UUID
import io.projectmagnest.core.openapi.content.model.Collection as ApiCollection
import io.projectmagnest.core.openapi.content.model.CollectionName as ApiCollectionName

/** The signed-in user's collections (CORE-COL-1 to 7) and what is in them. */
@RestController
class CollectionsController(
    private val collections: CollectionsUseCase,
    private val collectionNames: ListCollectionNamesUseCase,
) : CollectionsApi {
    override fun listCollections(
        limit: Int?,
        after: String?,
    ): ResponseEntity<CollectionPage> {
        val page = collections.list(currentOwner(), PageRequest.of(limit, after))
        return ResponseEntity.ok(CollectionPage(items = page.items.map { it.toApi() }, nextCursor = page.next?.value))
    }

    override fun listCollectionNames(): ResponseEntity<List<ApiCollectionName>> =
        ResponseEntity.ok(
            collectionNames.execute(currentOwner()).map {
                ApiCollectionName(it.id, it.name, hidden = it.hidden.takeIf { hidden -> hidden })
            },
        )

    override fun createCollection(collectionDetails: CollectionDetails): ResponseEntity<ApiCollection> =
        ResponseEntity
            .status(HttpStatus.CREATED)
            .body(collections.create(currentOwner(), collectionDetails.toCommand()).toApi())

    override fun getCollection(collectionId: UUID): ResponseEntity<ApiCollection> =
        ResponseEntity.ok(collections.get(currentOwner(), collectionId).toApi())

    override fun updateCollection(
        collectionId: UUID,
        collectionDetails: CollectionDetails,
    ): ResponseEntity<ApiCollection> =
        ResponseEntity.ok(collections.update(currentOwner(), collectionId, collectionDetails.toCommand()).toApi())

    override fun trashCollection(
        collectionId: UUID,
        withImages: Boolean,
    ): ResponseEntity<Unit> {
        collections.trash(currentOwner(), collectionId, withImages)
        return ResponseEntity.noContent().build()
    }

    override fun restoreCollection(
        collectionId: UUID,
        withImages: Boolean,
    ): ResponseEntity<ApiCollection> =
        ResponseEntity.ok(collections.restore(currentOwner(), collectionId, withImages).toApi())

    override fun listCollectionItems(
        collectionId: UUID,
        outsideSections: Boolean?,
        limit: Int?,
        after: String?,
    ): ResponseEntity<GridImagePage> =
        ResponseEntity.ok(
            collections
                .items(currentOwner(), collectionId, PageRequest.of(limit, after), outsideSections == true)
                .toApi(),
        )

    override fun addToCollection(
        collectionId: UUID,
        collectionAdditions: CollectionAdditions,
    ): ResponseEntity<Unit> {
        val entries =
            collectionAdditions.items.map {
                CollectionEntry(
                    it.itemId,
                    it.addedAt?.toInstant(),
                    it.sectionId,
                )
            }
        collections.add(currentOwner(), collectionId, entries)
        return ResponseEntity.noContent().build()
    }

    override fun removeFromCollection(
        collectionId: UUID,
        itemIds: ItemIds,
    ): ResponseEntity<CollectionRemovals> {
        val removed = collections.remove(currentOwner(), collectionId, itemIds.itemIds)
        return ResponseEntity.ok(
            CollectionRemovals(
                items = removed.map { CollectionAddition(it.itemId, it.addedAt?.toApi(), it.sectionId) },
            ),
        )
    }

    private fun CollectionDetails.toCommand() = CollectionCommand(name, description)
}
