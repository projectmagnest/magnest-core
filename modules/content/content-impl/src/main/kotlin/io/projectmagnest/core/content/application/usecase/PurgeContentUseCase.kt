package io.projectmagnest.core.content.application.usecase

import io.projectmagnest.core.content.application.port.ContentCleanupRepository
import io.projectmagnest.core.content.application.port.DeletedSectionRepository
import io.projectmagnest.core.content.application.port.UploadRequestRepository
import io.projectmagnest.core.content.domain.SectionUndo
import io.projectmagnest.core.storage.api.FileRelease
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.util.UUID

/** How many items and collections the clean-up removed for good. */
data class PurgeContentResult(
    val items: Int,
    val collections: Int,
)

/**
 * Removes content for good: items and collections whose time in the trash is over (`purge_at`, CORE-TRASH-5), and
 * everything of an account that is removed for good (CORE-USER-10). The stored files of purged items are released
 * right after each batch; storage's daily clean-up removes what is left (it asks content's
 * [io.projectmagnest.core.storage.api.FileUsage]).
 */
open class PurgeContentUseCase(
    private val cleanup: ContentCleanupRepository,
    private val release: FileRelease,
    private val uploadRequests: UploadRequestRepository,
    private val deletedSections: DeletedSectionRepository,
    private val clock: Clock,
) {
    /** In batches, each its own transaction, so that a large trash never holds long locks. */
    open fun purgeTrash(): PurgeContentResult {
        val now = clock.instant()
        var items = 0
        do {
            val deleted = cleanup.deleteItemsDue(now, BATCH)
            release.releaseQuietly(deleted.files)
            items += deleted.count
        } while (deleted.count == BATCH)
        var collections = 0
        do {
            val removed = cleanup.deleteCollectionsDue(now, BATCH)
            collections += removed
        } while (removed == BATCH)
        return PurgeContentResult(items, collections)
    }

    /** Forgets `Idempotency-Key`s of uploads older than 90 days; answers how many (EXT-QUEUE-3). */
    open fun forgetOldUploadKeys(): Int =
        uploadRequests.deleteCreatedBefore(clock.instant().minus(UploadImageUseCase.KEY_RETENTION))

    /** Forgets deleted sections that "Undo" can no longer put back (CORE-SEC-8); answers how many. */
    @Transactional
    open fun forgetDeletedSections(): Int = deletedSections.forgetDeletedUntil(SectionUndo.expiredAt(clock.instant()))

    /** In the transaction of the account's removal: if this fails, the account stays. */
    @Transactional
    open fun purgeOwner(owner: UUID) = cleanup.deleteEverythingOf(owner)

    companion object {
        const val BATCH = 500
    }
}
