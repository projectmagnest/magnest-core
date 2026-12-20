package io.projectmagnest.core.users.adapter.inbound.facade

import io.projectmagnest.core.users.api.AccountNotice
import io.projectmagnest.core.users.api.AccountNoticeKind
import io.projectmagnest.core.users.api.AccountRecoveryFacade
import io.projectmagnest.core.users.api.ResetLink
import io.projectmagnest.core.users.api.UserId
import io.projectmagnest.core.users.api.UserSummary
import io.projectmagnest.core.users.application.usecase.AccountNoticesUseCase
import io.projectmagnest.core.users.application.usecase.ResetLinksUseCase
import io.projectmagnest.core.users.domain.ResetLinkInvalidException
import org.springframework.stereotype.Component
import java.util.UUID

/** Implements [AccountRecoveryFacade] for the auth context and the server command. */
@Component
class AccountRecoveryFacadeAdapter(
    private val resetLinks: ResetLinksUseCase,
    private val notices: AccountNoticesUseCase,
) : AccountRecoveryFacade {
    override fun createResetLink(
        id: UserId,
        createdBy: UserId?,
    ): ResetLink = resetLinks.create(id, createdBy)

    override fun checkResetLink(token: String): UserSummary =
        resetLinks.findUser(token)?.toSummary() ?: throw ResetLinkInvalidException()

    override fun resetPassword(
        token: String,
        newPassword: String,
    ): UserId = resetLinks.resetPassword(token, newPassword)

    override fun openNotices(id: UserId): List<AccountNotice> = notices.open(id)

    override fun addNotice(
        id: UserId,
        kind: AccountNoticeKind,
    ) = notices.add(id, kind)

    override fun markNoticeSeen(
        id: UserId,
        noticeId: UUID,
    ) = notices.markSeen(id, noticeId)
}
