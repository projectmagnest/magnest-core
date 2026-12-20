package io.projectmagnest.core.users.application.port

import io.projectmagnest.core.users.api.AccountNotice
import io.projectmagnest.core.users.api.AccountNoticeKind
import io.projectmagnest.core.users.api.UserId
import java.time.Instant
import java.util.UUID

/** Notices a user sees once, after the next sign-in. */
interface AccountNoticeRepository {
    fun insert(
        id: UUID,
        userId: UserId,
        kind: AccountNoticeKind,
        createdAt: Instant,
    )

    /** Not seen yet, oldest first. */
    fun findOpen(userId: UserId): List<AccountNotice>

    fun markSeen(
        userId: UserId,
        noticeId: UUID,
        now: Instant,
    )
}
