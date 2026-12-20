package io.projectmagnest.core.content.application.usecase

import io.projectmagnest.core.common.paging.Page
import io.projectmagnest.core.common.paging.PageRequest
import io.projectmagnest.core.content.application.port.ItemListings
import io.projectmagnest.core.content.domain.ImageItem
import io.projectmagnest.core.content.domain.LibraryCounts
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

/** The library (CORE-LIB-1) and Unsorted (CORE-COL-8) of the signed-in user. */
open class LibraryUseCase(
    private val listings: ItemListings,
) {
    @Transactional(readOnly = true)
    open fun library(
        owner: UUID,
        request: PageRequest,
    ): Page<ImageItem> = listings.library(owner, request)

    @Transactional(readOnly = true)
    open fun unsorted(
        owner: UUID,
        request: PageRequest,
    ): Page<ImageItem> = listings.unsorted(owner, request)

    @Transactional(readOnly = true)
    open fun counts(owner: UUID): LibraryCounts = listings.counts(owner)
}
