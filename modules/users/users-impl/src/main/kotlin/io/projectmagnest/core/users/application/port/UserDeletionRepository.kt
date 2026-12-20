package io.projectmagnest.core.users.application.port

import io.projectmagnest.core.users.api.UserId
import java.time.Instant

/** Deleting accounts, restoring them and removing them for good (CORE-USER-10). */
interface UserDeletionRepository {
    /** Marks the account deleted at [at] by the admin [by], storing [byName] in case that admin is removed later. */
    fun markDeleted(
        id: UserId,
        at: Instant,
        by: UserId,
        byName: String,
    )

    /** The account is no longer deleted; whether it is disabled stays as it was. */
    fun clearDeletion(id: UserId)

    /** At most [limit] accounts deleted before [before], oldest deletion first. */
    fun findDeletedBefore(
        before: Instant,
        limit: Int,
    ): List<UserId>

    /** Removes the account for good, with its roles, links and notices. */
    fun delete(id: UserId)
}
