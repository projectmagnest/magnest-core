package io.projectmagnest.core.users.domain

import io.projectmagnest.core.common.error.BadRequestException
import io.projectmagnest.core.common.error.ConflictException
import io.projectmagnest.core.common.error.RuleViolationException
import io.projectmagnest.core.users.api.Role
import io.projectmagnest.core.users.api.UserId
import java.time.Duration
import java.time.Instant

/** Whether an account may be used. Deleted accounts can be restored for 30 days (CORE-USER-10). */
enum class UserStatus { ACTIVE, DISABLED, DELETED }

/** The tabs of Admin › Users: accounts that are not deleted, and deleted ones that can still be restored. */
enum class UserListing { CURRENT, DELETED }

/**
 * How a deleted account was deleted (CORE-USER-10). [deletedByName] is the deleting admin's current display name, or
 * the one stored with the deletion if that admin's account was removed for good since.
 */
data class Deletion(
    val deletedAt: Instant,
    val deletedBy: UserId,
    val deletedByName: String,
) {
    /** When the account and its content are removed for good. */
    val removedAt: Instant get() = deletedAt + RESTORE_PERIOD

    fun restorableAt(now: Instant): Boolean = now < removedAt

    companion object {
        /** CORE-USER-10: an admin can restore a deleted account for 30 days. */
        val RESTORE_PERIOD: Duration = Duration.ofDays(30)
    }
}

/**
 * An account as admins manage it (CORE-USER-4): never anything the user keeps.
 *
 * @property lastUsedAt the last recorded use of Magnest, at most a minute old; `null` if never.
 */
data class ManagedUser(
    val id: UserId,
    val username: String,
    val displayName: String,
    val roles: Set<Role>,
    val status: UserStatus,
    val joinedAt: Instant,
    val lastUsedAt: Instant?,
    val deletion: Deletion? = null,
) {
    val isActiveAdmin: Boolean get() = status == UserStatus.ACTIVE && Role.ADMIN in roles
}

/** How many accounts the tabs of Admin › Users count. */
data class UserCounts(
    val current: Int,
    val deleted: Int,
)

/**
 * A search in Admin › Users: part of the display name or username, ignoring case. Blank means everyone.
 */
@JvmInline
value class UserSearch private constructor(
    val text: String,
) {
    /** A `LIKE` pattern for "contains [text]", with `\` as the escape character for `%`, `_` and `\`. */
    fun containsPattern(): String =
        "%" +
            text
                .lowercase()
                .replace("\\", "\\\\")
                .replace("%", "\\%")
                .replace("_", "\\_") + "%"

    companion object {
        const val MAX_LENGTH = 100

        /** `null` for no search. */
        fun of(raw: String?): UserSearch? {
            val text = raw?.trim().orEmpty()
            if (text.length > MAX_LENGTH) throw SearchInvalidException()
            return text.ifEmpty { null }?.let(::UserSearch)
        }
    }
}

/**
 * The last active admin cannot be disabled, deleted or lose the Admin role (CORE-USER-6). The web app explains why
 * and suggests making someone else an admin first.
 */
class LastAdminException : ConflictException("users.last-admin", "The server needs at least one active admin.")

/** Only active users can become admins or get a reset link (CORE-USER-7, 9); enable the account first. */
class UserDisabledException :
    RuleViolationException("users.user-disabled", "The account is disabled; enable it first.")

/** Deleting asks the admin to type the username (CORE-USER-10); what they typed is something else. */
class ConfirmationMismatchException :
    RuleViolationException("users.confirmation-mismatch", "Type the username to confirm.")

/** The user's second factor is off already, maybe turned off by another admin a moment ago (CORE-USER-8). */
class SecondFactorOffException : ConflictException("users.second-factor-off", "The second factor is off already.")

/** An admin cannot disable or delete their own account; another admin must. */
class NotYourselfException :
    RuleViolationException("users.not-yourself", "Another admin has to do this for your own account.")

/** The search is longer than [UserSearch.MAX_LENGTH]. */
class SearchInvalidException :
    BadRequestException("users.search-invalid", "Search for at most ${UserSearch.MAX_LENGTH} characters.")
