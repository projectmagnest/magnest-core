package io.projectmagnest.core.users.application.usecase

import io.projectmagnest.core.common.paging.Page
import io.projectmagnest.core.common.paging.PageRequest
import io.projectmagnest.core.users.api.AccountAccess
import io.projectmagnest.core.users.api.Role
import io.projectmagnest.core.users.api.StorageUsage
import io.projectmagnest.core.users.api.UserDisabled
import io.projectmagnest.core.users.api.UserEnabled
import io.projectmagnest.core.users.api.UserId
import io.projectmagnest.core.users.application.port.InvitationRepository
import io.projectmagnest.core.users.application.port.UserAdministrationRepository
import io.projectmagnest.core.users.application.port.UserEventPublisher
import io.projectmagnest.core.users.domain.Deletion
import io.projectmagnest.core.users.domain.ManagedUser
import io.projectmagnest.core.users.domain.NotYourselfException
import io.projectmagnest.core.users.domain.UserCounts
import io.projectmagnest.core.users.domain.UserDisabledException
import io.projectmagnest.core.users.domain.UserListing
import io.projectmagnest.core.users.domain.UserNotFoundException
import io.projectmagnest.core.users.domain.UserSearch
import io.projectmagnest.core.users.domain.UserStatus
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.Instant

/**
 * Admins manage accounts (CORE-USER-4, 5, 6, 9): the lists, the Admin role, disabling and enabling. Never anything
 * a user keeps. Deleting is in [UserDeletionUseCase], reset links and second factors in [SignInHelpUseCase].
 *
 * Every change takes the administration lock, then checks that the caller is still an active admin and, where an
 * active admin could be lost, counts them (CORE-USER-6). Changes are idempotent: doing one again changes nothing.
 */
open class UserAdministrationUseCase(
    private val users: UserAdministrationRepository,
    private val invitations: InvitationRepository,
    private val events: UserEventPublisher,
    private val storage: StorageUsage,
    private val access: AccountAccess,
    private val clock: Clock,
) {
    @Transactional(readOnly = true)
    open fun list(
        listing: UserListing,
        search: String?,
        request: PageRequest,
    ): Page<AdminUserResult> {
        val page = users.list(listing, UserSearch.of(search), request, restorableSince())
        val details = details(page.items)
        return page.map { details.getValue(it.id) }
    }

    @Transactional(readOnly = true)
    open fun counts(): UserCounts = users.counts(restorableSince())

    /** Any account, also a deleted one, as long as it exists. */
    @Transactional(readOnly = true)
    open fun get(id: UserId): AdminUserResult {
        val user = users.find(id) ?: throw UserNotFoundException()
        return details(listOf(user)).getValue(id)
    }

    @Transactional
    open fun grantAdmin(
        admin: UserId,
        id: UserId,
    ): AdminUserResult =
        change(admin, id) { user ->
            if (user.status != UserStatus.ACTIVE) throw UserDisabledException()
            users.grantAdmin(id)
        }

    @Transactional
    open fun revokeAdmin(
        admin: UserId,
        id: UserId,
    ): AdminUserResult =
        change(admin, id) { user ->
            if (Role.ADMIN !in user.roles) return@change
            users.requireAnotherActiveAdmin(user)
            users.revokeAdmin(id)
            invitations.cancelAllBy(id, clock.instant())
        }

    @Transactional
    open fun disable(
        admin: UserId,
        id: UserId,
    ): AdminUserResult {
        if (admin == id) throw NotYourselfException()
        return change(admin, id) { user ->
            if (user.status == UserStatus.DISABLED) return@change
            users.requireAnotherActiveAdmin(user)
            val now = clock.instant()
            users.setDisabledAt(id, now)
            invitations.cancelAllBy(id, now)
            events.publish(UserDisabled(id))
        }
    }

    @Transactional
    open fun enable(
        admin: UserId,
        id: UserId,
    ): AdminUserResult =
        change(admin, id) { user ->
            if (user.status != UserStatus.DISABLED) return@change
            users.setDisabledAt(id, null)
            events.publish(UserEnabled(id))
        }

    /** For auth, when it records a session's use. */
    @Transactional
    open fun recordUse(
        id: UserId,
        at: Instant,
    ) = users.recordUse(id, at)

    /** Runs [action] on the not-deleted user [id] under the administration lock, for an active [admin]. */
    private fun change(
        admin: UserId,
        id: UserId,
        action: (ManagedUser) -> Unit,
    ): AdminUserResult {
        action(users.startChange(admin, id))
        return get(id)
    }

    private fun restorableSince(): Instant = clock.instant() - Deletion.RESTORE_PERIOD

    /** Storage and second factors of [list], asked once for all of them. */
    private fun details(list: List<ManagedUser>): Map<UserId, AdminUserResult> {
        if (list.isEmpty()) return emptyMap()
        val ids = list.map { it.id }
        val bytes = storage.bytesByUser(ids)
        val secondFactors = access.secondFactorSince(ids)
        return list.associate { it.id to AdminUserResult(it, bytes[it.id] ?: 0, secondFactors[it.id]) }
    }
}

/**
 * A user in Admin › Users, with the storage their library takes and since when their second factor is on (`null`:
 * off).
 */
data class AdminUserResult(
    val user: ManagedUser,
    val storageBytes: Long,
    val secondFactorSince: Instant? = null,
)
