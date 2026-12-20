package io.projectmagnest.core.users.api

import java.time.Instant
import java.util.UUID

/**
 * Getting back into an account: reset links (CORE-AUTH-10, 12) and the notices a user sees once after the next sign-in.
 * Signing out and the HTTP side belong to the auth context, which calls this.
 */
interface AccountRecoveryFacade {
    /**
     * A new reset link for the active user [id], valid for 24 hours; older open reset links of the user stop working.
     * [createdBy] is the admin who asked for it, `null` for the server command. Throws `users.user-not-found`.
     */
    fun createResetLink(
        id: UserId,
        createdBy: UserId?,
    ): ResetLink

    /**
     * The user a reset link is for. Throws `users.link-invalid` unless [token] names an open link (not used, replaced
     * or expired) of an active user.
     */
    fun checkResetLink(token: String): UserSummary

    /**
     * Uses the reset link up, stores [newPassword] and adds a [AccountNoticeKind.PASSWORD_RESET] notice, in the
     * caller's transaction. Throws `users.link-invalid` (also for a user who is no longer active) and
     * `users.password-invalid`; an invalid password leaves the link unused. Returns whose password it was.
     */
    fun resetPassword(
        token: String,
        newPassword: String,
    ): UserId

    /** Notices of the user that were not seen yet, oldest first. */
    fun openNotices(id: UserId): List<AccountNotice>

    fun addNotice(
        id: UserId,
        kind: AccountNoticeKind,
    )

    /** Marks the notice seen; one that is unknown, someone else's or seen already is ignored. */
    fun markNoticeSeen(
        id: UserId,
        noticeId: UUID,
    )
}

/** A reset link: [token] is the last part of `/reset-password/<token>`. Shown once; only its hash is stored. */
data class ResetLink(
    val token: String,
    val expiresAt: Instant,
) {
    val path: String get() = "/reset-password/$token"

    override fun toString(): String = "ResetLink(expiresAt=$expiresAt)"
}

data class AccountNotice(
    val id: UUID,
    val kind: AccountNoticeKind,
)

/** Changes to an account that its owner did not make themselves, or may not have made. */
enum class AccountNoticeKind {
    /** A new password was set with a reset link (CORE-AUTH-10). */
    PASSWORD_RESET,

    /** An admin turned the second factor off (CORE-AUTH-12, CORE-USER-8). */
    SECOND_FACTOR_OFF,
}
