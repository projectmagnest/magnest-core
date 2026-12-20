package io.projectmagnest.core.content.adapter.inbound.rest

import io.projectmagnest.core.common.paging.PageRequest
import io.projectmagnest.core.content.application.usecase.LibraryUseCase
import io.projectmagnest.core.openapi.content.api.LibraryApi
import io.projectmagnest.core.openapi.content.model.GridImagePage
import io.projectmagnest.core.openapi.content.model.LibraryCounts
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.RestController

/** The library (CORE-LIB-1) and Unsorted (CORE-COL-8). */
@RestController
class LibraryController(
    private val library: LibraryUseCase,
) : LibraryApi {
    override fun listLibrary(
        limit: Int?,
        after: String?,
    ): ResponseEntity<GridImagePage> =
        ResponseEntity.ok(library.library(currentOwner(), PageRequest.of(limit, after)).toApi())

    override fun listUnsorted(
        limit: Int?,
        after: String?,
    ): ResponseEntity<GridImagePage> =
        ResponseEntity.ok(library.unsorted(currentOwner(), PageRequest.of(limit, after)).toApi())

    override fun countLibrary(): ResponseEntity<LibraryCounts> {
        val counts = library.counts(currentOwner())
        return ResponseEntity.ok(LibraryCounts(images = counts.images, unsorted = counts.unsorted))
    }
}
