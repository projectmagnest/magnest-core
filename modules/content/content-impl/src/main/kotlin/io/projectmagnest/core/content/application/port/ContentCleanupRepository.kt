package io.projectmagnest.core.content.application.port

import io.projectmagnest.core.content.domain.DeletedImages
import java.time.Instant
import java.util.UUID

/** Removing content for good: when its time in the trash is over (CORE-TRASH-5), or with the account (CORE-USER-10). */
interface ContentCleanupRepository {
    /** Removes up to [limit] items in the trash whose `purge_at` is not after [now]; answers their stored files. */
    fun deleteItemsDue(
        now: Instant,
        limit: Int,
    ): DeletedImages

    /** Removes up to [limit] collections in the trash whose `purge_at` is not after [now]; answers how many. */
    fun deleteCollectionsDue(
        now: Instant,
        limit: Int,
    ): Int

    /** Removes every item and collection of [owner]. */
    fun deleteEverythingOf(owner: UUID)
}
