package io.projectmagnest.core.auth.application.usecase

import io.projectmagnest.core.users.api.AccountNotice
import io.projectmagnest.core.users.api.AccountRecoveryFacade
import io.projectmagnest.core.users.api.UserId
import java.util.UUID

/**
 * The notices a signed-in user sees once (CORE-AUTH-10). They are kept by the users context; they are delivered with
 * "who am I", so they are never shown on the sign-in page, where anyone could read them.
 */
class SeeAccountNoticesUseCase(
    private val recovery: AccountRecoveryFacade,
) {
    fun open(userId: UserId): List<AccountNotice> = recovery.openNotices(userId)

    fun markSeen(
        userId: UserId,
        noticeId: UUID,
    ) = recovery.markNoticeSeen(userId, noticeId)
}
