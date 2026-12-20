package io.projectmagnest.core.users.application.port

import io.projectmagnest.core.users.api.UserId
import io.projectmagnest.core.users.domain.NamesInUse
import io.projectmagnest.core.users.domain.StoredCredentials
import io.projectmagnest.core.users.domain.User

/** Stores accounts and their roles. */
interface UserRepository {
    fun anyAdminExists(): Boolean

    /**
     * Stores a new account. Throws [io.projectmagnest.core.users.domain.AccountTakenException] when its username or
     * email address was taken in the meantime (unique indexes).
     */
    fun insert(
        user: User,
        passwordHash: String,
    )

    /** The user if it is neither disabled nor deleted. */
    fun findActive(id: UserId): User?

    /** The active user with this username, ignoring case. */
    fun findActiveByUsername(username: String): User?

    /** Every active user with the admin role. */
    fun findActiveAdmins(): List<User>

    /** Password hash and state of the account [id], active or not. */
    fun findCredentials(id: UserId): StoredCredentials?

    fun updatePasswordHash(
        id: UserId,
        passwordHash: String,
    )

    /**
     * Whether any account, also a disabled or deleted one, has this username or this email address, ignoring case.
     * One query for both, so a form can name both fields at once.
     */
    fun namesInUse(
        username: String,
        email: String?,
    ): NamesInUse

    /** The account whose username or email address is [login], ignoring case; also disabled and deleted ones. */
    fun findCredentialsByLogin(login: String): StoredCredentials?
}
