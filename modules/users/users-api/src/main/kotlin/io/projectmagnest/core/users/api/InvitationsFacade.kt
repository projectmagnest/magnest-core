package io.projectmagnest.core.users.api

/**
 * Joining with an invitation link (CORE-USER-2). The auth context calls it from its public join endpoints, because it
 * owns public endpoints, the HTTPS rule and sessions.
 */
interface InvitationsFacade {
    /**
     * Who sent the invitation [token]. Throws `users.invitation-invalid` unless it is open (not used, cancelled or
     * expired) and its admin is still an active admin.
     */
    fun checkInvitation(token: String): InvitationCheck

    /**
     * Uses the invitation up and creates a Member from [account], in the caller's transaction (so signing in can join
     * it). Nothing is used up when it throws: `users.invitation-invalid`, `users.username-taken`,
     * `users.email-taken`, `users.username-and-email-taken`, or a `users.*-invalid` code of a field.
     */
    fun join(
        token: String,
        account: NewAccount,
    ): UserSummary
}

data class InvitationCheck(
    /** Display name of the admin who made the invitation. */
    val invitedBy: String,
)
