package io.projectmagnest.core.auth.application.port

import io.projectmagnest.core.users.api.UserSummary
import java.util.UUID

/** The password step of signing in. Passwords belong to the users context. */
interface PasswordChecker {
    /** The account named by [login] (username or email, ignoring case), active or not. */
    fun findAccountId(login: String): UUID?

    /** The user if the login names an active account and the password is right; otherwise `null`. */
    fun checkPassword(
        login: String,
        password: String,
    ): UserSummary?

    /** Whether [password] is the password of the active user [userId]. */
    fun verifyPassword(
        userId: UUID,
        password: String,
    ): Boolean

    /** Stores a new password; throws `users.password-invalid` if it is empty. */
    fun changePassword(
        userId: UUID,
        newPassword: String,
    )
}
