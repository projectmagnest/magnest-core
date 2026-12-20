package io.projectmagnest.core.content.application.usecase

import io.projectmagnest.core.content.application.port.CollectionRepository
import io.projectmagnest.core.content.application.port.ItemRepository
import io.projectmagnest.core.content.domain.CollectionNotFoundException
import io.projectmagnest.core.content.domain.Duplicate
import io.projectmagnest.core.content.domain.ImageFile
import io.projectmagnest.core.content.domain.ImageItem
import io.projectmagnest.core.content.domain.ImageKind
import io.projectmagnest.core.content.domain.NewImage
import io.projectmagnest.core.content.domain.UploadFileName
import io.projectmagnest.core.storage.api.ImageUploads
import io.projectmagnest.core.storage.api.SaveMode
import io.projectmagnest.core.storage.api.StoredFiles
import io.projectmagnest.core.storage.api.StoredImage
import io.projectmagnest.core.storage.api.UploadLimits
import java.io.InputStream
import java.time.Clock
import java.time.temporal.ChronoUnit
import java.util.UUID

/** One image to save (CORE-IMG-1 to 7, 10). */
data class UploadImageCommand(
    val owner: UUID,
    val input: InputStream,
    val mode: SaveMode,
    val collectionId: UUID?,
    val saveDuplicates: Boolean,
    val fileName: String?,
)

/** Saved, or held back because the user already has exactly this file. */
sealed interface UploadImageResult {
    data class Saved(
        val image: ImageItem,
    ) : UploadImageResult

    data class HeldBack(
        val duplicate: Duplicate,
    ) : UploadImageResult
}

/**
 * Saves one uploaded image: storage checks and keeps the file, content records the item. A file whose exact bytes
 * (before compression) the user already has outside the trash is held back unless [UploadImageCommand.saveDuplicates]
 * (CORE-IMG-7); only the user's own items are compared. Not one transaction: processing takes long, and a stored
 * file without an item is removed by storage's clean-up.
 */
class UploadImageUseCase(
    private val uploads: ImageUploads,
    private val files: StoredFiles,
    private val items: ItemRepository,
    private val collections: CollectionRepository,
    private val clock: Clock,
    private val newId: () -> UUID = UUID::randomUUID,
) {
    /** The limits storage applies to one image, for the save popup (CORE-IMG-4, 5). */
    fun limits(): UploadLimits = uploads.limits()

    fun execute(command: UploadImageCommand): UploadImageResult {
        val fileName = UploadFileName.ofOptional(command.fileName)
        val collectionId = command.collectionId
        if (collectionId != null && !collections.exists(command.owner, collectionId)) {
            throw CollectionNotFoundException()
        }
        val received = uploads.receive(command.input)
        val duplicate = if (command.saveDuplicates) null else duplicateOf(command.owner, received.sha256)
        if (duplicate != null) {
            uploads.discard(received)
            return UploadImageResult.HeldBack(duplicate)
        }
        val stored = uploads.store(received, command.mode)
        val image = NewImage(newId(), command.owner, stored.toFile(), fileName, clock.instant().truncatedTo(MICROS))
        if (!items.insertImage(image, collectionId)) throw CollectionNotFoundException()
        return UploadImageResult.Saved(
            ImageItem(image.id, image.owner, null, null, fileName, null, image.file, image.savedAt),
        )
    }

    private fun duplicateOf(
        owner: UUID,
        sha256: String,
    ): Duplicate? {
        val candidates = files.findByFingerprint(sha256).map { it.value }.toSet()
        return if (candidates.isEmpty()) null else items.findDuplicate(owner, candidates)
    }

    private fun StoredImage.toFile() =
        ImageFile(id.value, ImageKind.valueOf(format.name), width, height, size, animated, animatedPreview)

    private companion object {
        val MICROS: ChronoUnit = ChronoUnit.MICROS
    }
}
