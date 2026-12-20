package io.projectmagnest.core.users.application.usecase

import io.projectmagnest.core.users.api.UserDeleted
import io.projectmagnest.core.users.api.UserId
import io.projectmagnest.core.users.api.UserPurged
import io.projectmagnest.core.users.api.UserRestored
import io.projectmagnest.core.users.application.port.InvitationRepository
import io.projectmagnest.core.users.application.port.OneTimeLinkRepository
import io.projectmagnest.core.users.application.port.UserAdministrationRepository
import io.projectmagnest.core.users.application.port.UserDeletionRepository
import io.projectmagnest.core.users.application.port.UserEventPublisher
import io.projectmagnest.core.users.domain.ConfirmationMismatchException
import io.projectmagnest.core.users.domain.Deletion
import io.projectmagnest.core.users.domain.NotYourselfException
import io.projectmagnest.core.users.domain.UserNotFoundException
import org.springframework.transaction.annotation.Transactional
import java.time.Clock

/**
 * Deleting an account with 30 days to change one's mind (CORE-USER-10): deleted accounts can be restored, then the
 * clean-up job removes them for good. Content and shares follow the events `UserDeleted`, `UserRestored` and
 * `UserPurged`; the account's username and email address stay reserved until it is removed.
 */
open class UserDeletionUseCase(
    private val users: UserAdministrationRepository,
    private val deletions: UserDeletionRepository,
    private val invitations: InvitationRepository,
    private val links: OneTimeLinkRepository,
    private val events: UserEventPublisher,
    private val clock: Clock,
) {
    /** [confirmUsername] is what the admin typed to confirm: the username, ignoring case and surrounding spaces. */
    @Transactional
    open fun delete(
        admin: UserId,
        id: UserId,
        confirmUsername: String,
    ) {
        if (admin == id) throw NotYourselfException()
        val user = users.startChange(admin, id)
        if (!confirmUsername.trim().equals(user.username, ignoreCase = true)) throw ConfirmationMismatchException()
        users.requireAnotherActiveAdmin(user)
        val now = clock.instant()
        val adminName = users.find(admin)!!.displayName
        deletions.markDeleted(id, now, admin, adminName)
        invitations.cancelAllBy(id, now)
        // A reset link made before must not work again after a restore.
        links.cancelOpenResetLinks(id, now)
        events.publish(UserDeleted(id))
    }

    /** Within [Deletion.RESTORE_PERIOD] of the deletion; an account that is not deleted stays as it is. */
    @Transactional
    open fun restore(
        admin: UserId,
        id: UserId,
    ) {
        val user = users.startChangeOfAny(admin, id)
        val deletion = user.deletion ?: return
        if (!deletion.restorableAt(clock.instant())) throw UserNotFoundException()
        deletions.clearDeletion(id)
        events.publish(UserRestored(id))
    }

    /** Accounts whose restore period is over, for the clean-up job: at most [limit], oldest deletion first. */
    @Transactional(readOnly = true)
    open fun dueForRemoval(limit: Int = PURGE_BATCH): List<UserId> =
        deletions.findDeletedBefore(clock.instant() - Deletion.RESTORE_PERIOD, limit)

    /**
     * Removes the account [id] for good if its restore period is over (checked again under the lock, in case it was
     * restored a moment ago). `UserPurged` is published first, so others remove what they keep in the same
     * transaction. Returns whether it was removed.
     */
    @Transactional
    open fun remove(id: UserId): Boolean {
        users.lockAdministration()
        val deletion = users.find(id)?.deletion
        val due = deletion != null && !deletion.restorableAt(clock.instant())
        if (due) {
            events.publish(UserPurged(id))
            deletions.delete(id)
        }
        return due
    }

    companion object {
        /** How many accounts one run of the clean-up job removes at most; the rest follow the next day. */
        const val PURGE_BATCH = 500
    }
}
