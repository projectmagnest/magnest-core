package io.projectmagnest.core.users.application.port

import io.projectmagnest.core.common.paging.Page
import io.projectmagnest.core.common.paging.PageRequest
import io.projectmagnest.core.users.api.UserId
import io.projectmagnest.core.users.domain.Invitation
import io.projectmagnest.core.users.domain.InvitationSummary
import java.time.Instant
import java.util.UUID

/** Invitation links, stored by the hash of their token. "Open" means not used, not cancelled and not expired. */
interface InvitationRepository {
    fun insert(invitation: Invitation)

    /** Open invitations of every admin, newest first. */
    fun listOpen(
        request: PageRequest,
        now: Instant,
    ): Page<InvitationSummary>

    /** Cancels the open invitation [id]; `false` if there is none. */
    fun cancel(
        id: UUID,
        now: Instant,
    ): Boolean

    /** Cancels every open invitation made by [admin]; returns how many. */
    fun cancelAllBy(
        admin: UserId,
        now: Instant,
    ): Int

    /** The admin who made the open invitation with this hash, if that admin is still an active admin. */
    fun findOpenCreator(
        tokenHash: ByteArray,
        now: Instant,
    ): UserId?

    /**
     * Marks the open invitation with this hash used, if its admin is still an active admin, in one statement, so it
     * works only once even when used twice at the same moment. Returns the admin, `null` when there is no such one.
     */
    fun use(
        tokenHash: ByteArray,
        now: Instant,
    ): UserId?
}
