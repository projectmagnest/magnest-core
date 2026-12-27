package io.projectmagnest.core.content.adapter.inbound.rest

import io.projectmagnest.core.common.paging.PageRequest
import io.projectmagnest.core.content.application.usecase.TrashUseCase
import io.projectmagnest.core.content.domain.TrashedImage
import io.projectmagnest.core.openapi.content.api.TrashApi
import io.projectmagnest.core.openapi.content.model.CollectionRef
import io.projectmagnest.core.openapi.content.model.ItemIds
import io.projectmagnest.core.openapi.content.model.PreviewSize
import io.projectmagnest.core.openapi.content.model.TrashSummary
import io.projectmagnest.core.openapi.content.model.TrashedCollection
import io.projectmagnest.core.openapi.content.model.TrashedCollectionPage
import io.projectmagnest.core.openapi.content.model.TrashedImageDetail
import io.projectmagnest.core.openapi.content.model.TrashedImagePage
import io.projectmagnest.core.storage.api.FileVariant
import org.springframework.core.io.Resource
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.RestController
import java.util.UUID
import io.projectmagnest.core.openapi.content.model.TrashedImage as ApiTrashedImage

/** The signed-in user's trash (CORE-TRASH-2, 4). Restoring goes through the items and collections endpoints. */
@RestController
class TrashController(
    private val trash: TrashUseCase,
) : TrashApi {
    override fun getTrashSummary(): ResponseEntity<TrashSummary> {
        val summary = trash.summary(currentOwner())
        return ResponseEntity.ok(
            TrashSummary(summary.period.days, summary.counts.images, summary.counts.collections),
        )
    }

    override fun listTrashedImages(
        limit: Int?,
        after: String?,
    ): ResponseEntity<TrashedImagePage> {
        val page = trash.images(currentOwner(), PageRequest.of(limit, after))
        return ResponseEntity.ok(TrashedImagePage(page.items.map { it.toApi() }, page.next?.value))
    }

    override fun listTrashedCollections(
        limit: Int?,
        after: String?,
    ): ResponseEntity<TrashedCollectionPage> {
        val page = trash.collections(currentOwner(), PageRequest.of(limit, after))
        val items =
            page.items.map {
                TrashedCollection(
                    id = it.id,
                    name = it.name,
                    imageCount = it.imageCount,
                    newestImages = it.newestImages.map { image -> image.toGridImage() },
                    deletedAt = it.dates.deletedAt.toApi(),
                    purgeAt = it.dates.purgeAt.toApi(),
                    hidden = it.hidden.takeIf { hidden -> hidden },
                    imagesTrashedWithIt = it.imagesTrashedWithIt.takeIf { count -> count > 0 },
                )
            }
        return ResponseEntity.ok(TrashedCollectionPage(items, page.next?.value))
    }

    override fun getTrashedImage(itemId: UUID): ResponseEntity<TrashedImageDetail> {
        val result = trash.image(currentOwner(), itemId)
        val trashed = result.trashed
        return ResponseEntity.ok(
            TrashedImageDetail(
                image = trashed.image.toGridImage(),
                propertySize = trashed.image.file.size,
                deletedAt = trashed.dates.deletedAt.toApi(),
                purgeAt = trashed.dates.purgeAt.toApi(),
                collections = result.collections.map { CollectionRef(it.id, it.name) },
            ),
        )
    }

    override fun getTrashedImagePreview(
        itemId: UUID,
        size: PreviewSize,
    ): ResponseEntity<Resource> = trash.preview(currentOwner(), itemId, FileVariant.valueOf(size.name)).toResponse()

    override fun deleteImagesForever(itemIds: ItemIds): ResponseEntity<Unit> {
        trash.deleteImagesForever(currentOwner(), itemIds.itemIds)
        return ResponseEntity.noContent().build()
    }

    override fun deleteCollectionForever(collectionId: UUID): ResponseEntity<Unit> {
        trash.deleteCollectionForever(currentOwner(), collectionId)
        return ResponseEntity.noContent().build()
    }

    override fun emptyTrash(): ResponseEntity<Unit> {
        trash.empty(currentOwner())
        return ResponseEntity.noContent().build()
    }

    private fun TrashedImage.toApi() =
        ApiTrashedImage(image.toGridImage(), dates.deletedAt.toApi(), dates.purgeAt.toApi())
}
