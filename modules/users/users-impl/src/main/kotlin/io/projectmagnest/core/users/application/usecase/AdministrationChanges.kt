package io.projectmagnest.core.users.application.usecase

import io.projectmagnest.core.users.api.UserId
import io.projectmagnest.core.users.application.port.UserAdministrationRepository
import io.projectmagnest.core.users.domain.AdminRequiredException
import io.projectmagnest.core.users.domain.LastAdminException
import io.projectmagnest.core.users.domain.ManagedUser
import io.projectmagnest.core.users.domain.UserNotFoundException
import io.projectmagnest.core.users.domain.UserStatus

/*
 * The steps every change by an admin starts with (CORE-USER-6). Shared by the administration use cases; each runs
 * inside the caller's transaction.
 */

/**
 * Takes the administration lock, then checks that [admin] is still an active admin; returns the account [id], which
 * may be deleted. Throws `users.admin-required` and `users.user-not-found`.
 */
internal fun UserAdministrationRepository.startChangeOfAny(
    admin: UserId,
    id: UserId,
): ManagedUser {
    lockAdministration()
    if (find(admin)?.isActiveAdmin != true) throw AdminRequiredException()
    return find(id) ?: throw UserNotFoundException()
}

/** Like [startChangeOfAny] for an account that is not deleted; a deleted one counts as not found. */
internal fun UserAdministrationRepository.startChange(
    admin: UserId,
    id: UserId,
): ManagedUser =
    startChangeOfAny(admin, id).takeUnless { it.status == UserStatus.DELETED } ?: throw UserNotFoundException()

/** Losing [user] as an active admin must leave another one. Call only after [startChange] took the lock. */
internal fun UserAdministrationRepository.requireAnotherActiveAdmin(user: ManagedUser) {
    if (user.isActiveAdmin && countActiveAdmins() <= 1) throw LastAdminException()
}
