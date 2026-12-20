package io.projectmagnest.core.users.adapter.inbound.facade

import io.projectmagnest.core.users.api.InvitationCheck
import io.projectmagnest.core.users.api.InvitationsFacade
import io.projectmagnest.core.users.api.NewAccount
import io.projectmagnest.core.users.api.UserSummary
import io.projectmagnest.core.users.application.usecase.InvitationsUseCase
import org.springframework.stereotype.Component

/** Implements [InvitationsFacade] for auth's public join endpoints. */
@Component
class InvitationsFacadeAdapter(
    private val invitations: InvitationsUseCase,
) : InvitationsFacade {
    override fun checkInvitation(token: String): InvitationCheck =
        InvitationCheck(invitedBy = invitations.check(token).displayName.value)

    override fun join(
        token: String,
        account: NewAccount,
    ): UserSummary = invitations.join(token, account).toSummary()
}
