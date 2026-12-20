package io.projectmagnest.core.users.application.port

import io.projectmagnest.core.users.api.UserId
import io.projectmagnest.core.users.domain.OneTimeLink
import java.time.Instant

/** Reset links (later also invitations), stored by the hash of their token. */
interface OneTimeLinkRepository {
    fun insert(link: OneTimeLink)

    /** Cancels the user's reset links that are neither used nor expired. */
    fun cancelOpenResetLinks(
        userId: UserId,
        now: Instant,
    )

    /** The user of the open (not used, cancelled or expired) reset link with this hash. */
    fun findOpenResetLinkUser(
        tokenHash: ByteArray,
        now: Instant,
    ): UserId?

    /**
     * Marks the open reset link with this hash used and returns its user, in one statement, so a link works only
     * once even when used twice at the same moment. `null` when there is no open link.
     */
    fun useResetLink(
        tokenHash: ByteArray,
        now: Instant,
    ): UserId?

    /** Deletes links that expired before [before]. Returns how many. */
    fun deleteExpiredBefore(before: Instant): Int
}
