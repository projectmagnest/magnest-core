package io.projectmagnest.core.auth.application.usecase

import io.projectmagnest.core.auth.api.HttpsRequirement
import io.projectmagnest.core.auth.domain.HttpsRequiredException
import io.projectmagnest.core.users.api.InvitationsFacade
import io.projectmagnest.core.users.api.NewAccount
import org.springframework.transaction.annotation.Transactional

/**
 * Joining with an invitation link (CORE-USER-2): the users context checks and uses up the invitation and creates the
 * Member; here the new user is signed in at once, in the same transaction. A public server accepts the password only
 * over HTTPS (CORE-START-6).
 */
open class JoinUseCase(
    private val invitations: InvitationsFacade,
    private val httpsRequirement: HttpsRequirement,
    private val startWebSession: StartWebSessionUseCase,
) {
    /** Display name of the admin who sent the invitation; the users context throws `users.invitation-invalid`. */
    @Transactional(readOnly = true)
    open fun check(
        token: String,
        secureConnection: Boolean,
    ): String {
        requireHttps(secureConnection)
        return invitations.checkInvitation(token).invitedBy
    }

    @Transactional
    open fun execute(command: JoinCommand): StartedWebSessionResult {
        requireHttps(command.secureConnection)
        val user = invitations.join(command.token, command.account)
        return startWebSession.execute(StartWebSessionCommand(user.id, command.userAgent))
    }

    private fun requireHttps(secureConnection: Boolean) {
        if (httpsRequirement.requiresHttps() && !secureConnection) throw HttpsRequiredException()
    }
}

data class JoinCommand(
    val token: String,
    val account: NewAccount,
    val secureConnection: Boolean,
    val userAgent: String?,
) {
    override fun toString(): String = "JoinCommand(account=$account, secureConnection=$secureConnection)"
}
