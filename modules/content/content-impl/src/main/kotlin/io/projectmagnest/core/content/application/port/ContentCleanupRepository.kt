package io.projectmagnest.core.content.application.port

import java.time.Instant
import java.util.UUID

/** Removing content for good: after 30 days in the trash, or with the account (CORE-USER-10). */
interface ContentCleanupRepository {
    /** Removes up to [limit] items that were moved to the trash before [before]; answers how many. */
    fun deleteItemsTrashedBefore(
        before: Instant,
        limit: Int,
    ): Int

    /** Removes up to [limit] collections that were moved to the trash before [before]; answers how many. */
    fun deleteCollectionsTrashedBefore(
        before: Instant,
        limit: Int,
    ): Int

    /** Removes every item and collection of [owner]. */
    fun deleteEverythingOf(owner: UUID)
}
