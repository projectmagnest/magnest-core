package io.projectmagnest.core.content.adapter.inbound.rest

import io.projectmagnest.core.content.application.usecase.DownloadResult
import io.projectmagnest.core.content.application.usecase.ItemDetailResult
import io.projectmagnest.core.content.application.usecase.ItemFilesUseCase
import io.projectmagnest.core.content.application.usecase.ItemsUseCase
import io.projectmagnest.core.content.domain.CollectionNotFoundException
import io.projectmagnest.core.content.domain.Grid
import io.projectmagnest.core.openapi.content.api.ItemsApi
import io.projectmagnest.core.openapi.content.model.CollectionRef
import io.projectmagnest.core.openapi.content.model.DownloadFormat
import io.projectmagnest.core.openapi.content.model.GridContext
import io.projectmagnest.core.openapi.content.model.ItemDetail
import io.projectmagnest.core.openapi.content.model.ItemDetailsUpdate
import io.projectmagnest.core.openapi.content.model.ItemIds
import io.projectmagnest.core.openapi.content.model.ItemsInCollections
import io.projectmagnest.core.openapi.content.model.PreviewSize
import io.projectmagnest.core.storage.api.ConversionFormat
import io.projectmagnest.core.storage.api.FileVariant
import org.springframework.core.io.InputStreamResource
import org.springframework.core.io.Resource
import org.springframework.http.ContentDisposition
import org.springframework.http.HttpHeaders
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.RestController
import java.io.FilterInputStream
import java.nio.file.Files
import java.nio.file.Path
import java.util.UUID

/** One image of the signed-in user: the item view (CORE-ITEM-1 to 7), its files, the trash. */
@RestController
class ItemsController(
    private val items: ItemsUseCase,
    private val itemFiles: ItemFilesUseCase,
) : ItemsApi {
    override fun getItem(
        itemId: UUID,
        `in`: GridContext?,
        collectionId: UUID?,
    ): ResponseEntity<ItemDetail> =
        ResponseEntity.ok(items.get(currentOwner(), itemId, gridOf(`in`, collectionId)).toApi())

    override fun updateItemDetails(
        itemId: UUID,
        itemDetailsUpdate: ItemDetailsUpdate,
    ): ResponseEntity<ItemDetail> =
        ResponseEntity.ok(
            items
                .updateDetails(currentOwner(), itemId, itemDetailsUpdate.title, itemDetailsUpdate.description)
                .toApi(),
        )

    override fun trashItems(itemIds: ItemIds): ResponseEntity<Unit> {
        items.trash(currentOwner(), itemIds.itemIds)
        return ResponseEntity.noContent().build()
    }

    override fun restoreItems(itemIds: ItemIds): ResponseEntity<Unit> {
        items.restore(currentOwner(), itemIds.itemIds)
        return ResponseEntity.noContent().build()
    }

    override fun countItemsInCollections(itemIds: ItemIds): ResponseEntity<ItemsInCollections> =
        ResponseEntity.ok(ItemsInCollections(items.countInCollections(currentOwner(), itemIds.itemIds)))

    override fun getItemFile(itemId: UUID): ResponseEntity<Resource> =
        itemFiles.file(currentOwner(), itemId).toResponse()

    override fun getItemPreview(
        itemId: UUID,
        size: PreviewSize,
    ): ResponseEntity<Resource> = itemFiles.preview(currentOwner(), itemId, FileVariant.valueOf(size.name)).toResponse()

    override fun downloadItem(
        itemId: UUID,
        format: DownloadFormat?,
    ): ResponseEntity<Resource> {
        val conversion = format?.takeIf { it != DownloadFormat.ORIGINAL }?.let { ConversionFormat.valueOf(it.name) }
        val download = itemFiles.download(currentOwner(), itemId, conversion)
        val disposition = ContentDisposition.attachment().filename(download.name, Charsets.UTF_8).build()
        val response =
            ResponseEntity
                .ok()
                .header(
                    HttpHeaders.CONTENT_DISPOSITION,
                    disposition.toString(),
                ).headers(fileHeaders())
        return when (download) {
            is DownloadResult.Stored -> {
                response
                    .contentType(MediaType.parseMediaType(download.content.mimeType))
                    .contentLength(download.content.size)
                    .body(InputStreamResource(download.content.open()))
            }

            is DownloadResult.Converted -> {
                // Converted into a temporary file first, so that a failure is an error answer, not a broken file.
                val file = Files.createTempFile("magnest-download-", ".tmp")
                var written = false
                try {
                    Files.newOutputStream(file).use(download.writeTo)
                    written = true
                } finally {
                    if (!written) Files.deleteIfExists(file)
                }
                response
                    .contentType(MediaType.parseMediaType(download.mimeType))
                    .contentLength(Files.size(file))
                    .body(InputStreamResource(DeleteOnClose(file)))
            }
        }
    }

    private fun gridOf(
        context: GridContext?,
        collectionId: UUID?,
    ): Grid? =
        when (context) {
            null -> null
            GridContext.LIBRARY -> Grid.Library
            GridContext.UNSORTED -> Grid.Unsorted
            GridContext.COLLECTION -> Grid.InCollection(collectionId ?: throw CollectionNotFoundException())
        }

    private fun ItemDetailResult.toApi() =
        ItemDetail(
            image = image.toGridImage(),
            propertySize = image.file.size,
            collections = collections.map { CollectionRef(it.id, it.name) },
            description = image.description,
            fileName = image.fileName,
            sourceUrl = image.sourceUrl,
            screenshot = image.screenshot,
            previousId = neighbours.previous,
            nextId = neighbours.next,
        )

    /** Reads a temporary file and removes it once the answer is sent. */
    private class DeleteOnClose(
        private val file: Path,
    ) : FilterInputStream(Files.newInputStream(file)) {
        override fun close() {
            try {
                super.close()
            } finally {
                Files.deleteIfExists(file)
            }
        }
    }
}
