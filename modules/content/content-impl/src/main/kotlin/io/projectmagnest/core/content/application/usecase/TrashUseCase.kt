package io.projectmagnest.core.content.application.usecase

import io.projectmagnest.core.common.paging.Page
import io.projectmagnest.core.common.paging.PageRequest
import io.projectmagnest.core.content.application.port.ItemRepository
import io.projectmagnest.core.content.application.port.TrashRepository
import io.projectmagnest.core.content.domain.CollectionNotFoundException
import io.projectmagnest.core.content.domain.CollectionRef
import io.projectmagnest.core.content.domain.ItemNotFoundException
import io.projectmagnest.core.content.domain.ItemSelection
import io.projectmagnest.core.content.domain.PreviewNotFoundException
import io.projectmagnest.core.content.domain.TrashCounts
import io.projectmagnest.core.content.domain.TrashPeriod
import io.projectmagnest.core.content.domain.TrashedCollection
import io.projectmagnest.core.content.domain.TrashedImage
import io.projectmagnest.core.storage.api.FileContent
import io.projectmagnest.core.storage.api.FileRelease
import io.projectmagnest.core.storage.api.FileVariant
import io.projectmagnest.core.storage.api.StoredFileId
import io.projectmagnest.core.storage.api.StoredFiles
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

/** What the trash page says on top: how long things are kept here, and the numbers of the tabs. */
data class TrashSummaryResult(
    val period: TrashPeriod,
    val counts: TrashCounts,
)

/** One image in the trash with the collections it returns to (CORE-TRASH-2). */
data class TrashedImageResult(
    val trashed: TrashedImage,
    val collections: List<CollectionRef>,
)

/**
 * The signed-in user's trash (CORE-TRASH-2, 4): looking at it and deleting forever. Restoring uses
 * [ItemsUseCase.restore] and [CollectionsUseCase.restore]. Only ever the user's own entries that are in the trash.
 *
 * Deleting forever is not one long transaction: each batch of rows goes in its own, and the stored files are
 * released after it (rows first, files afterwards). Nothing here needs free disk space (CORE-TRASH-4).
 */
open class TrashUseCase(
    private val trash: TrashRepository,
    private val items: ItemRepository,
    private val files: StoredFiles,
    private val release: FileRelease,
    private val period: TrashPeriod,
) {
    @Transactional(readOnly = true)
    open fun summary(owner: UUID): TrashSummaryResult = TrashSummaryResult(period, trash.counts(owner))

    @Transactional(readOnly = true)
    open fun images(
        owner: UUID,
        request: PageRequest,
    ): Page<TrashedImage> = trash.images(owner, request)

    @Transactional(readOnly = true)
    open fun collections(
        owner: UUID,
        request: PageRequest,
    ): Page<TrashedCollection> = trash.collections(owner, request)

    @Transactional(readOnly = true)
    open fun image(
        owner: UUID,
        id: UUID,
    ): TrashedImageResult = TrashedImageResult(trashedImage(owner, id), items.collectionsOf(id))

    /** [variant]: one of the previews; the stored file itself is not offered while the image is in the trash. */
    open fun preview(
        owner: UUID,
        id: UUID,
        variant: FileVariant,
    ): FileContent {
        require(variant != FileVariant.STORED) { "Not a preview: $variant" }
        val image = trashedImage(owner, id).image
        return files.open(StoredFileId(image.file.fileId), variant) ?: throw PreviewNotFoundException()
    }

    open fun deleteImagesForever(
        owner: UUID,
        ids: List<UUID>,
    ) {
        release.releaseQuietly(trash.deleteImages(owner, ItemSelection.of(ids)))
    }

    /** The images of the collection stay (CORE-TRASH-4). */
    open fun deleteCollectionForever(
        owner: UUID,
        id: UUID,
    ) {
        if (!trash.deleteCollection(owner, id)) throw CollectionNotFoundException()
    }

    /** "Empty trash": everything on both tabs, in batches. */
    open fun empty(owner: UUID) {
        do {
            val deleted = trash.deleteImagesOf(owner, BATCH)
            release.releaseQuietly(deleted.files)
        } while (deleted.count == BATCH)
        while (trash.deleteCollectionsOf(owner, BATCH) == BATCH) {
            // The next batch.
        }
    }

    private fun trashedImage(
        owner: UUID,
        id: UUID,
    ): TrashedImage = trash.findImage(owner, id) ?: throw ItemNotFoundException()

    private companion object {
        const val BATCH = 500
    }
}
