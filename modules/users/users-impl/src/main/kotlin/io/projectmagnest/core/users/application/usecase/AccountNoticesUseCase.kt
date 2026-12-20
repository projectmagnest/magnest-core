package io.projectmagnest.core.users.application.usecase

import io.projectmagnest.core.users.api.AccountNotice
import io.projectmagnest.core.users.api.AccountNoticeKind
import io.projectmagnest.core.users.api.UserId
import io.projectmagnest.core.users.application.port.AccountNoticeRepository
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.util.UUID

/** Notices shown once after the next sign-in: password reset (CORE-AUTH-10), second factor turned off by an admin. */
open class AccountNoticesUseCase(
    private val notices: AccountNoticeRepository,
    private val clock: Clock,
) {
    @Transactional(readOnly = true)
    open fun open(userId: UserId): List<AccountNotice> = notices.findOpen(userId)

    @Transactional
    open fun add(
        userId: UserId,
        kind: AccountNoticeKind,
    ) = notices.insert(UUID.randomUUID(), userId, kind, clock.instant())

    @Transactional
    open fun markSeen(
        userId: UserId,
        noticeId: UUID,
    ) = notices.markSeen(userId, noticeId, clock.instant())
}
