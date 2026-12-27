package io.projectmagnest.core.content.adapter.inbound.rest

import io.projectmagnest.core.content.application.usecase.RoomForImagesResult
import io.projectmagnest.core.content.application.usecase.RoomForImagesUseCase
import io.projectmagnest.core.content.application.usecase.SaveOptionsUseCase
import io.projectmagnest.core.content.application.usecase.UploadImageCommand
import io.projectmagnest.core.content.application.usecase.UploadImageResult
import io.projectmagnest.core.content.application.usecase.UploadImageUseCase
import io.projectmagnest.core.openapi.content.api.ImagesApi
import io.projectmagnest.core.openapi.content.model.CompressionSettings
import io.projectmagnest.core.openapi.content.model.DiskSpace
import io.projectmagnest.core.openapi.content.model.DiskState
import io.projectmagnest.core.openapi.content.model.DuplicateHandling
import io.projectmagnest.core.openapi.content.model.DuplicateOf
import io.projectmagnest.core.openapi.content.model.ImageLimits
import io.projectmagnest.core.openapi.content.model.ImageUploadResult
import io.projectmagnest.core.openapi.content.model.SaveMode
import io.projectmagnest.core.openapi.content.model.SaveOptions
import org.springframework.core.io.InputStreamResource
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.RestController
import java.util.UUID
import io.projectmagnest.core.storage.api.SaveMode as StorageSaveMode

/** Saving one image per request; the body is the file, streamed to storage (CORE-IMG-1 to 7). */
@RestController
class ImagesController(
    private val upload: UploadImageUseCase,
    private val roomForImages: RoomForImagesUseCase,
    private val saveOptions: SaveOptionsUseCase,
) : ImagesApi {
    override fun getSaveOptions(): ResponseEntity<SaveOptions> {
        val options = saveOptions.execute(currentOwner(), admin = currentUserIsAdmin())
        val settings = options.settings
        return ResponseEntity.ok(
            SaveOptions(
                limits = ImageLimits(options.limits.maxFileSize, options.limits.maxPixels),
                compression = CompressionSettings(settings.maxSide, settings.quality),
                originalsAllowed = !settings.alwaysCompress,
                lastSaveMode = if (settings.lastChoiceCompressed) SaveMode.COMPRESSED else SaveMode.ORIGINAL,
                diskSpace = options.room.toApi(),
            ),
        )
    }

    override fun getDiskSpace(): ResponseEntity<DiskSpace> =
        ResponseEntity.ok(roomForImages.execute(admin = currentUserIsAdmin()).toApi())

    private fun RoomForImagesResult.toApi() = DiskSpace(DiskState.valueOf(state.name), freeBytes, totalBytes)

    override fun getImageLimits(): ResponseEntity<ImageLimits> =
        upload.limits().let { ResponseEntity.ok(ImageLimits(it.maxFileSize, it.maxPixels)) }

    override fun uploadImage(
        mode: SaveMode,
        body: InputStreamResource,
        collectionId: UUID?,
        sectionId: UUID?,
        duplicates: DuplicateHandling?,
        fileName: String?,
        sourceUrl: String?,
        screenshot: Boolean?,
        screenshotApp: String?,
        idempotencyKey: String?,
    ): ResponseEntity<ImageUploadResult> {
        val result =
            body.inputStream.use { input ->
                upload.execute(
                    UploadImageCommand(
                        owner = currentOwner(),
                        input = input,
                        mode = StorageSaveMode.valueOf(mode.name),
                        collectionId = collectionId,
                        saveDuplicates = duplicates == DuplicateHandling.SAVE,
                        fileName = fileName,
                        sourceUrl = sourceUrl,
                        screenshot = screenshot == true,
                        screenshotApp = screenshotApp,
                        idempotencyKey = idempotencyKey,
                        sectionId = sectionId,
                    ),
                )
            }
        return when (result) {
            is UploadImageResult.Saved -> {
                ResponseEntity
                    .status(HttpStatus.CREATED)
                    .apply { if (result.replayed) header(REPLAYED_HEADER, "true") }
                    .body(ImageUploadResult(item = result.image.toGridImage(), storedAs = result.image.file.storedAs()))
            }

            is UploadImageResult.HeldBack -> {
                ResponseEntity.ok(
                    ImageUploadResult(
                        duplicateOf =
                            DuplicateOf(
                                result.duplicate.itemId,
                                result.duplicate.savedAt.toApi(),
                                collectionId = result.duplicate.hiddenIn,
                            ),
                    ),
                )
            }
        }
    }

    private companion object {
        /** Says that the answer is the one a request with the same `Idempotency-Key` got before. */
        const val REPLAYED_HEADER = "Idempotent-Replayed"
    }
}
