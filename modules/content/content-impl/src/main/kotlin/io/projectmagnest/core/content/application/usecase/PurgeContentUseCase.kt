package io.projectmagnest.core.content.application.usecase

import io.projectmagnest.core.content.application.port.ContentCleanupRepository
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.Duration
import java.util.UUID

/** How many items and collections the daily clean-up removed for good. */
data class PurgeContentResult(
    val items: Int,
    val collections: Int,
)

/**
 * Removes content for good: items and collections 30 days after they were moved to the trash, and everything of an
 * account that is removed for good (CORE-USER-10). Stored files that nothing uses any more are then removed by
 * storage's own clean-up, which asks content ([io.projectmagnest.core.storage.api.FileUsage]).
 */
open class PurgeContentUseCase(
    private val cleanup: ContentCleanupRepository,
    private val clock: Clock,
) {
    /** In batches, each its own statement, so that a large trash never holds long locks. */
    open fun purgeTrash(): PurgeContentResult {
        val before = clock.instant().minus(TRASH_KEPT)
        val items = drain { cleanup.deleteItemsTrashedBefore(before, BATCH) }
        val collections = drain { cleanup.deleteCollectionsTrashedBefore(before, BATCH) }
        return PurgeContentResult(items, collections)
    }

    /** In the transaction of the account's removal: if this fails, the account stays. */
    @Transactional
    open fun purgeOwner(owner: UUID) = cleanup.deleteEverythingOf(owner)

    private fun drain(batch: () -> Int): Int {
        var total = 0
        do {
            val removed = batch()
            total += removed
        } while (removed == BATCH)
        return total
    }

    companion object {
        /** How long items and collections stay in the trash (CORE-TRASH-2). */
        val TRASH_KEPT: Duration = Duration.ofDays(30)
        const val BATCH = 500
    }
}
