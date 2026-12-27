package io.projectmagnest.core.content.application.usecase

import io.projectmagnest.core.content.application.port.CollectionRepository
import io.projectmagnest.core.content.application.port.ItemRepository
import io.projectmagnest.core.content.application.port.SaveSettingsSource
import io.projectmagnest.core.content.application.port.SectionRepository
import io.projectmagnest.core.content.application.port.UploadClaim
import io.projectmagnest.core.content.application.port.UploadRequestRepository
import io.projectmagnest.core.content.domain.CollectionNotFoundException
import io.projectmagnest.core.content.domain.CompressionInfo
import io.projectmagnest.core.content.domain.Duplicate
import io.projectmagnest.core.content.domain.IdempotencyKey
import io.projectmagnest.core.content.domain.ImageFile
import io.projectmagnest.core.content.domain.ImageItem
import io.projectmagnest.core.content.domain.ImageKind
import io.projectmagnest.core.content.domain.NewImage
import io.projectmagnest.core.content.domain.ScreenshotApp
import io.projectmagnest.core.content.domain.SectionNotFoundException
import io.projectmagnest.core.content.domain.SourceUrl
import io.projectmagnest.core.content.domain.UploadFileName
import io.projectmagnest.core.content.domain.UploadInProgressException
import io.projectmagnest.core.storage.api.CompressionSettings
import io.projectmagnest.core.storage.api.ImageUploads
import io.projectmagnest.core.storage.api.SaveMode
import io.projectmagnest.core.storage.api.StoredFiles
import io.projectmagnest.core.storage.api.StoredImage
import io.projectmagnest.core.storage.api.UploadLimits
import java.io.InputStream
import java.time.Clock
import java.time.Duration
import java.time.temporal.ChronoUnit
import java.util.UUID

/**
 * One image to save (CORE-IMG-1 to 7, 10; EXT-IMG-1, 5; EXT-QUEUE-3).
 *
 * @property sourceUrl the page the image was saved from, as the client sent it
 * @property idempotencyKey the `Idempotency-Key` header as sent; repeats with it never save the image twice
 */
data class UploadImageCommand(
    val owner: UUID,
    val input: InputStream,
    val mode: SaveMode,
    val collectionId: UUID?,
    val saveDuplicates: Boolean,
    val fileName: String?,
    val sourceUrl: String? = null,
    val screenshot: Boolean = false,
    val idempotencyKey: String? = null,
    /** The app a screenshot was taken in, as the client sent it (MOB-IMG-4); kept only with [screenshot]. */
    val screenshotApp: String? = null,
    /** A section of [collectionId] to save into (CORE-SEC-9). */
    val sectionId: UUID? = null,
)

/** Saved, or held back because the user already has exactly this file. */
sealed interface UploadImageResult {
    /** @property replayed the key had saved this image before: nothing was saved now */
    data class Saved(
        val image: ImageItem,
        val replayed: Boolean = false,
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
 *
 * With an `Idempotency-Key` the request first claims the key. A key that already saved an image answers that image
 * again without reading the file; a key another request is still saving waits up to [MAX_WAIT] for its answer, then
 * asks the client to come back later. The key is completed in the item's transaction; a duplicate held back or an
 * error gives it up, so the client can send it again (with `duplicates=save` after "Save anyway").
 *
 * The owner's size and quality are read when the image arrives (CORE-IMG-14); while an admin has turned originals off,
 * an image sent as the original is compressed too, never refused (CORE-IMG-16).
 */
class UploadImageUseCase(
    private val uploads: ImageUploads,
    private val files: StoredFiles,
    private val items: ItemRepository,
    private val collections: CollectionRepository,
    private val sections: SectionRepository,
    private val requests: UploadRequestRepository,
    private val settings: SaveSettingsSource,
    private val clock: Clock,
    private val newId: () -> UUID = UUID::randomUUID,
    private val sleep: (Duration) -> Unit = { Thread.sleep(it) },
) {
    /** The limits storage applies to one image, for the save popup (CORE-IMG-4, 5). */
    fun limits(): UploadLimits = uploads.limits()

    fun execute(request: UploadImageCommand): UploadImageResult {
        val fileName = UploadFileName.ofOptional(request.fileName)
        val sourceUrl = SourceUrl.ofOptional(request.sourceUrl)
        // Checked before the file is read; kept cleaned in the command (MOB-IMG-4).
        val command =
            request.copy(screenshotApp = ScreenshotApp.ofOptional(request.screenshotApp, request.screenshot))
        val key = IdempotencyKey.ofOptional(command.idempotencyKey)
        val replay = key?.let { claim(command.owner, it) }
        return when {
            key == null -> save(command, fileName, sourceUrl, null)
            replay != null -> UploadImageResult.Saved(replay, replayed = true)
            else -> saveClaimed(command, fileName, sourceUrl, key)
        }
    }

    /** Saves with the claimed [key]; gives it up unless an image was saved (held back as a duplicate, or an error). */
    private fun saveClaimed(
        command: UploadImageCommand,
        fileName: String?,
        sourceUrl: String?,
        key: UUID,
    ): UploadImageResult {
        var saved = false
        try {
            return save(command, fileName, sourceUrl, key).also { saved = it is UploadImageResult.Saved }
        } finally {
            if (!saved) requests.release(command.owner, key)
        }
    }

    /** `null` when the key is this request's now; else the image it saved before. */
    private fun claim(
        owner: UUID,
        key: UUID,
    ): ImageItem? {
        repeat(MAX_WAIT.dividedBy(POLL).toInt() + 1) { attempt ->
            if (attempt > 0) sleep(POLL)
            val now = clock.instant()
            when (val claim = requests.claim(owner, key, now, now.minus(STALE_AFTER))) {
                UploadClaim.Claimed -> return null
                is UploadClaim.Done -> return claim.image
                UploadClaim.Pending -> Unit
            }
        }
        throw UploadInProgressException(RETRY_AFTER)
    }

    private fun save(
        command: UploadImageCommand,
        fileName: String?,
        sourceUrl: String?,
        key: UUID?,
    ): UploadImageResult {
        val collectionId = command.collectionId
        checkTarget(command)
        val received = uploads.receive(command.input)
        val duplicate = if (command.saveDuplicates) null else duplicateOf(command.owner, received.sha256)
        if (duplicate != null) {
            uploads.discard(received)
            return UploadImageResult.HeldBack(duplicate)
        }
        val saveSettings = settings.of(command.owner)
        val mode = if (saveSettings.alwaysCompress) SaveMode.COMPRESSED else command.mode
        val stored =
            uploads.store(received, mode, CompressionSettings(saveSettings.maxSide, saveSettings.quality))
        val image =
            NewImage(
                id = newId(),
                owner = command.owner,
                file = stored.toFile(),
                fileName = fileName,
                savedAt = clock.instant().truncatedTo(MICROS),
                sourceUrl = sourceUrl,
                screenshot = command.screenshot,
                screenshotApp = command.screenshotApp,
                idempotencyKey = key,
            )
        if (!items.insertImage(image, collectionId, command.sectionId)) throw CollectionNotFoundException()
        return UploadImageResult.Saved(
            ImageItem(
                image.id,
                image.owner,
                null,
                null,
                fileName,
                sourceUrl,
                image.file,
                image.savedAt,
                screenshot = image.screenshot,
                screenshotApp = image.screenshotApp,
            ),
        )
    }

    /** The collection and section to save into must be the owner's, before the file is stored. */
    private fun checkTarget(command: UploadImageCommand) {
        val collectionId = command.collectionId
        if (collectionId != null && !collections.exists(command.owner, collectionId)) {
            throw CollectionNotFoundException()
        }
        val sectionId = command.sectionId ?: return
        if (collectionId == null || sections.existing(collectionId, setOf(sectionId)).isEmpty()) {
            throw SectionNotFoundException()
        }
    }

    private fun duplicateOf(
        owner: UUID,
        sha256: String,
    ): Duplicate? {
        val candidates = files.findByFingerprint(sha256).map { it.value }.toSet()
        return if (candidates.isEmpty()) null else items.findDuplicate(owner, candidates)
    }

    private fun StoredImage.toFile() =
        ImageFile(
            id.value,
            ImageKind.valueOf(format.name),
            width,
            height,
            size,
            animated,
            animatedPreview,
            compression?.let {
                CompressionInfo(it.maxSide, it.quality, it.originalWidth, it.originalHeight, it.originalSize)
            },
        )

    companion object {
        private val MICROS: ChronoUnit = ChronoUnit.MICROS

        /** How long a repeat waits for the request that is still saving the same key. */
        val MAX_WAIT: Duration = Duration.ofSeconds(30)
        val POLL: Duration = Duration.ofMillis(500)

        /** What the client is told to wait when the other request is still not done. */
        val RETRY_AFTER: Duration = Duration.ofSeconds(5)

        /** A pending key this old belongs to a request that died (images take seconds, not minutes). */
        val STALE_AFTER: Duration = Duration.ofMinutes(10)

        /** How long a key answers repeats (PRD backend "Repeated requests"). */
        val KEY_RETENTION: Duration = Duration.ofDays(90)
    }
}
