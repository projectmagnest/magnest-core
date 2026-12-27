package io.projectmagnest.core.content.adapter.inbound.rest

import io.projectmagnest.core.content.application.usecase.HidingUseCase
import io.projectmagnest.core.openapi.content.api.HiddenCollectionsApi
import io.projectmagnest.core.openapi.content.model.CollectionTrashCheck
import io.projectmagnest.core.openapi.content.model.LibraryChange
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.RestController
import java.util.UUID

/** Hiding the signed-in user's collections from the library (CORE-HID-1, 2) and the question before the trash (6). */
@RestController
class HiddenCollectionsController(
    private val hiding: HidingUseCase,
) : HiddenCollectionsApi {
    override fun hideCollection(collectionId: UUID): ResponseEntity<LibraryChange> =
        ResponseEntity.ok(LibraryChange(hiding.hide(currentOwner(), collectionId)))

    override fun showCollection(collectionId: UUID): ResponseEntity<LibraryChange> =
        ResponseEntity.ok(LibraryChange(hiding.show(currentOwner(), collectionId)))

    override fun checkCollectionTrash(collectionId: UUID): ResponseEntity<CollectionTrashCheck> {
        val check = hiding.trashCheck(currentOwner(), collectionId)
        return ResponseEntity.ok(CollectionTrashCheck(check.imageCount, check.imagesInNoOtherCollection))
    }
}
