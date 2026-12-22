package io.projectmagnest.core.users.api

import java.time.Instant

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

    /** The active user with this username, ignoring case; `null` if there is none. For the server command. */
    fun findActiveUserByUsername(username: String): UserSummary?

    /** Every active admin, by username. For the server command (CORE-AUTH-12). */
    fun listActiveAdmins(): List<UserSummary>

    /**
     * The id of the account whose username or email address is [login], ignoring case and surrounding spaces;
     * disabled and deleted accounts included. Used to count wrong passwords per account (CORE-AUTH-2), so the
     * username and the email address share one count.
     */
    fun findAccountId(login: String): UserId?

    /**
     * The user if [login] (username or email address, ignoring case) names an active account and [password] is its
     * password; otherwise `null`, with no hint why (CORE-AUTH-1). Takes about the same time whether or not the
     * account exists, so the answer time does not reveal it either.
     */
    fun checkPassword(
        login: String,
        password: String,
    ): UserSummary?

    /**
     * Whether [password] is the password of the active user [id]; for actions that ask for it again (CORE-AUTH-4,
     * 6, 9).
     */
    fun verifyPassword(
        id: UserId,
        password: String,
    ): Boolean

    /**
     * Sets a new password for the active user [id] (CORE-AUTH-9). The caller checked the current one. Throws
     * `users.password-invalid` when it is empty. Ending other sessions is up to the caller.
     */
    fun changePassword(
        id: UserId,
        newPassword: String,
    )

    /**
     * Notes that the user used Magnest at [at] (Admin › Users, "last use"). Called by auth when it records a
     * session's use, at most once a minute per session; an older time than the stored one changes nothing.
     */
    fun recordUse(
        id: UserId,
        at: Instant,
    )

    /** How the active user [id] saves images (CORE-IMG-3, 14, 16); `null` if there is no such active user. */
    fun imageSaveSettings(id: UserId): ImageSaveSettings?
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
