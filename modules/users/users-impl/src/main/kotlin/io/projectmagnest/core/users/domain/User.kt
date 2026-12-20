package io.projectmagnest.core.users.domain

import io.projectmagnest.core.common.error.ConflictException
import io.projectmagnest.core.common.error.NotFoundException
import io.projectmagnest.core.users.api.Role
import io.projectmagnest.core.users.api.UserId
import java.time.Instant

/** A Magnest account. The password hash is kept out of this class; only the persistence adapter sees it. */
data class User(
    val id: UserId,
    val username: Username,
    val displayName: DisplayName,
    val email: EmailAddress?,
    val roles: Set<Role>,
    val createdAt: Instant,
) {
    init {
        require(Role.MEMBER in roles) { "Every user is a member" }
    }

    companion object {
        /** The person who installs the server has both roles (PRD users-and-access, server roles). */
        val FIRST_ADMIN_ROLES: Set<Role> = setOf(Role.ADMIN, Role.MEMBER)
    }
}

/** The first admin can be created only once. */
class AdminExistsException :
    ConflictException("users.admin-exists", "An admin exists already; the first admin cannot be created again.")

/** No active user with this id (unknown, disabled or deleted). */
class UserNotFoundException : NotFoundException("users.user-not-found", "No such active user.")
