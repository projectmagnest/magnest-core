package io.projectmagnest.core.users.application.port

import io.projectmagnest.core.users.api.UserId
import io.projectmagnest.core.users.domain.User

/** Stores accounts and their roles. */
interface UserRepository {
    fun anyAdminExists(): Boolean

    fun insert(
        user: User,
        passwordHash: String,
    )

    /** The user if it is neither disabled nor deleted. */
    fun findActive(id: UserId): User?
}
