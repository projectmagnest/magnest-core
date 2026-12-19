package io.projectmagnest.core.users.api

/** What other contexts may ask the users context. */
interface UsersFacade {
    /**
     * Creates the first admin of the server, with the roles [Role.ADMIN] and [Role.MEMBER] (CORE-START-3).
     * Joins the caller's transaction. The caller makes sure that only one request gets here (CORE-START-5);
     * this method still refuses when an admin exists already (`users.admin-exists`).
     *
     * Throws rule violations with the codes `users.username-invalid`, `users.display-name-invalid`,
     * `users.email-invalid` and `users.password-invalid` for invalid input.
     */
    fun createFirstAdmin(account: NewAccount): UserSummary

    /** The user if it exists and may use Magnest (not disabled, not deleted); otherwise `null`. */
    fun findActiveUser(id: UserId): UserSummary?
}

/** Input for a new account, as typed by the person. The users context validates it. */
data class NewAccount(
    val username: String,
    val displayName: String,
    val password: String,
    val email: String?,
) {
    override fun toString(): String = "NewAccount(username=$username, displayName=$displayName, email=$email)"
}

/** A user as other contexts see it. */
data class UserSummary(
    val id: UserId,
    val username: String,
    val displayName: String,
    val roles: Set<Role>,
)
