package io.projectmagnest.core.content.application.port

import io.projectmagnest.core.common.paging.Page
import io.projectmagnest.core.common.paging.PageRequest
import io.projectmagnest.core.content.domain.DeletedImages
import io.projectmagnest.core.content.domain.TrashCounts
import io.projectmagnest.core.content.domain.TrashedCollection
import io.projectmagnest.core.content.domain.TrashedImage
import java.util.UUID

/**
 * The owner's trash (CORE-TRASH-2, 4): what is in it, and deleting it forever. Every deletion is its own short
 * transaction and answers the stored files of the deleted images, so that they can be released afterwards (rows
 * first, files afterwards).
 */
interface TrashRepository {
    fun counts(owner: UUID): TrashCounts

    /** Images in the trash, last deleted first. */
    fun images(
        owner: UUID,
        request: PageRequest,
    ): Page<TrashedImage>

    /** Collections in the trash, last deleted first. */
    fun collections(
        owner: UUID,
        request: PageRequest,
    ): Page<TrashedCollection>

    /** The owner's image [id] if it is in the trash; `null` otherwise. */
    fun findImage(
        owner: UUID,
        id: UUID,
    ): TrashedImage?

    /** Deletes the owner's images among [ids] that are in the trash; answers their stored files. */
    fun deleteImages(
        owner: UUID,
        ids: Set<UUID>,
    ): Set<UUID>

    /** Deletes up to [limit] of the owner's images in the trash; answers their stored files and how many went. */
    fun deleteImagesOf(
        owner: UUID,
        limit: Int,
    ): DeletedImages

    /** Deletes the owner's collection if it is in the trash; `false` otherwise. Its images stay. */
    fun deleteCollection(
        owner: UUID,
        id: UUID,
    ): Boolean

    /** Deletes up to [limit] of the owner's collections in the trash; answers how many. */
    fun deleteCollectionsOf(
        owner: UUID,
        limit: Int,
    ): Int
}
