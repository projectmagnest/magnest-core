package io.projectmagnest.core.content.application.port

import io.projectmagnest.core.common.paging.Page
import io.projectmagnest.core.common.paging.PageRequest
import io.projectmagnest.core.content.domain.Grid
import io.projectmagnest.core.content.domain.ImageItem
import io.projectmagnest.core.content.domain.LibraryCounts
import io.projectmagnest.core.content.domain.Neighbours
import java.util.UUID

/** The grids of images, loaded in parts, each in a fixed order that ends with the id. */
interface ItemListings {
    /** Every image outside the trash, newest first (CORE-LIB-1). */
    fun library(
        owner: UUID,
        request: PageRequest,
    ): Page<ImageItem>

    /** Images in no collection outside the trash, newest first (CORE-COL-8). */
    fun unsorted(
        owner: UUID,
        request: PageRequest,
    ): Page<ImageItem>

    /** Images of a collection, newest addition first (CORE-COL-4); the caller checked the collection. */
    fun collection(
        collectionId: UUID,
        request: PageRequest,
    ): Page<ImageItem>

    /** Images of a section, newest addition to the collection first (CORE-SEC-3); the caller checked both. */
    fun section(
        collectionId: UUID,
        sectionId: UUID,
        request: PageRequest,
    ): Page<ImageItem>

    /** Images of a collection in no section, newest addition first (CORE-SEC-2); the caller checked it. */
    fun outsideSections(
        collectionId: UUID,
        request: PageRequest,
    ): Page<ImageItem>

    fun counts(owner: UUID): LibraryCounts

    /** The images before and after [item] in [grid]'s order; none if the item is not in that grid. */
    fun neighbours(
        item: ImageItem,
        grid: Grid,
    ): Neighbours
}
