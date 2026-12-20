package io.projectmagnest.core.users.domain

import io.projectmagnest.core.common.error.ConflictException
import io.projectmagnest.core.common.error.ForbiddenException
import io.projectmagnest.core.common.error.NotFoundException
import io.projectmagnest.core.users.api.UserId
import java.time.Duration
import java.time.Instant
import java.util.UUID

/**
 * An invitation link (CORE-USER-1): `/join/<token>`, works once, expires after 7 days, and stops working when the
 * admin who made it is no longer an active admin. Stored in `one_time_link` (kind `invitation`), hash only.
 */
data class Invitation(
    val id: UUID,
    val tokenHash: ByteArray,
    val tokenStart: String,
    val createdBy: UserId,
    val createdAt: Instant,
    val expiresAt: Instant,
) {
    override fun equals(other: Any?): Boolean = other is Invitation && other.id == id

    override fun hashCode(): Int = id.hashCode()

    companion object {
        val LIFETIME: Duration = Duration.ofDays(7)

        fun create(
            token: LinkToken,
            createdBy: UserId,
            now: Instant,
        ) = Invitation(UUID.randomUUID(), token.hash(), token.start(), createdBy, now, now + LIFETIME)

        fun path(token: LinkToken): String = "/join/${token.value}"
    }
}

/** An open invitation as admins see it in the list (CORE-USER-3). */
data class InvitationSummary(
    val id: UUID,
    val tokenStart: String,
    val createdAt: Instant,
    val expiresAt: Instant,
    val createdBy: UserId,
    val createdByName: String,
)

/** Unknown, used, cancelled, expired, or its admin is no longer an active admin: all look the same. */
class InvitationInvalidException :
    NotFoundException("users.invitation-invalid", "This invitation does not work (any more).")

/** Cancelling something that is not an open invitation. */
class InvitationNotFoundException : NotFoundException("users.invitation-not-found", "No such open invitation.")

/** Only an active admin may do this. */
class AdminRequiredException : ForbiddenException("users.admin-required", "Only an active admin may do this.")

/**
 * The username or email address belongs to another account, also a deleted one in its 30 days (CORE-USER-2, 10).
 * One code for each case, so the form can mark both fields at once.
 */
class AccountTakenException private constructor(
    code: String,
) : ConflictException(code, "The username or email address belongs to another account.") {
    companion object {
        /** Another account has the email address (CORE-USER-11). */
        fun emailTaken() = AccountTakenException("users.email-taken")

        fun of(
            usernameTaken: Boolean,
            emailTaken: Boolean,
        ): AccountTakenException? =
            when {
                usernameTaken && emailTaken -> AccountTakenException("users.username-and-email-taken")
                usernameTaken -> AccountTakenException("users.username-taken")
                emailTaken -> emailTaken()
                else -> null
            }
    }
}

/** Which of the asked names some account, also a disabled or deleted one, already has (ignoring case). */
data class NamesInUse(
    val username: Boolean,
    val email: Boolean,
)
