package io.projectmagnest.core.auth.application.usecase

import io.projectmagnest.core.auth.api.HttpsRequirement
import io.projectmagnest.core.auth.application.port.FailedSignInStore
import io.projectmagnest.core.auth.application.port.PendingSignInRepository
import io.projectmagnest.core.auth.application.port.SecondFactorRepository
import io.projectmagnest.core.auth.application.port.WebSessionRepository
import io.projectmagnest.core.auth.domain.HttpsRequiredException
import io.projectmagnest.core.auth.domain.LoginKey
import io.projectmagnest.core.users.api.AccountRecoveryFacade
import org.springframework.transaction.annotation.Transactional

/**
 * Setting a new password with a reset link (CORE-AUTH-10). The users context checks and uses up the link and stores
 * the password; here the user is signed out everywhere in the same transaction, and the count of wrong passwords for
 * the account is forgotten, so a locked-out admin (CORE-AUTH-12) can sign in at once. The second factor stays on.
 */
open class ResetPasswordWithLinkUseCase(
    private val recovery: AccountRecoveryFacade,
    private val httpsRequirement: HttpsRequirement,
    private val sessions: WebSessionRepository,
    private val pendingSignIns: PendingSignInRepository,
    private val failedSignIns: FailedSignInStore,
    private val secondFactors: SecondFactorRepository,
) {
    /** Whose link it is; the users context throws `users.link-invalid` if it does not work. */
    @Transactional(readOnly = true)
    open fun check(
        token: String,
        secureConnection: Boolean,
    ): ResetLinkCheckResult {
        requireHttps(secureConnection)
        val user = recovery.checkResetLink(token)
        return ResetLinkCheckResult(user.username, secondFactors.find(user.id.value)?.enabled == true)
    }

    @Transactional
    open fun execute(command: ResetPasswordWithLinkCommand) {
        requireHttps(command.secureConnection)
        val userId = recovery.resetPassword(command.token, command.newPassword)
        sessions.deleteByUserExcept(userId.value, keep = null)
        pendingSignIns.deleteByUser(userId.value)
        failedSignIns.clearAll(LoginKey.forAccount(userId.value))
    }

    private fun requireHttps(secureConnection: Boolean) {
        if (httpsRequirement.requiresHttps() && !secureConnection) throw HttpsRequiredException()
    }
}

data class ResetLinkCheckResult(
    val username: String,
    /** It stays on; the page says so. */
    val secondFactorEnabled: Boolean,
)

data class ResetPasswordWithLinkCommand(
    val token: String,
    val newPassword: String,
    val secureConnection: Boolean,
) {
    override fun toString(): String = "ResetPasswordWithLinkCommand(secureConnection=$secureConnection)"
}
