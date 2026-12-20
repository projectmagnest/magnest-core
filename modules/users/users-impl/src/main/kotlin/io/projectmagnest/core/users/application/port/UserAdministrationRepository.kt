package io.projectmagnest.core.users.application.port

import io.projectmagnest.core.common.paging.Page
import io.projectmagnest.core.common.paging.PageRequest
import io.projectmagnest.core.users.api.UserId
import io.projectmagnest.core.users.domain.ManagedUser
import io.projectmagnest.core.users.domain.UserCounts
import io.projectmagnest.core.users.domain.UserListing
import io.projectmagnest.core.users.domain.UserSearch
import java.time.Instant

/** Accounts as admins manage them: lists, roles, disabling. */
interface UserAdministrationRepository {
    /**
     * Waits until no other transaction changes roles or account states, and holds that until this transaction ends.
     * Every change that could leave the server without an active admin takes it first, then counts the active
     * admins (CORE-USER-6), so two admins removing each other at the same moment cannot both succeed.
     */
    fun lockAdministration()

    /**
     * [UserListing.CURRENT]: users that are not deleted, by display name ignoring case, then id.
     * [UserListing.DELETED]: users deleted after [deletedAfter], newest deletion first, then id.
     */
    fun list(
        listing: UserListing,
        search: UserSearch?,
        request: PageRequest,
        deletedAfter: Instant,
    ): Page<ManagedUser>

    /** Deleted users count only when deleted after [deletedAfter]. */
    fun counts(deletedAfter: Instant): UserCounts

    /** Any account, also a disabled or deleted one. */
    fun find(id: UserId): ManagedUser?

    fun countActiveAdmins(): Int

    /** Adds the Admin role; nothing changes when the user has it. */
    fun grantAdmin(id: UserId)

    /** Removes the Admin role; nothing changes when the user does not have it. */
    fun revokeAdmin(id: UserId)

    /** Disables the account at [at], or enables it with `null`. */
    fun setDisabledAt(
        id: UserId,
        at: Instant?,
    )

    /** Stores [at] as the last use unless a later one is stored already. */
    fun recordUse(
        id: UserId,
        at: Instant,
    )
}
