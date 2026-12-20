package io.projectmagnest.core.auth.application.usecase

import io.projectmagnest.core.auth.application.port.FailedSignInStore
import io.projectmagnest.core.auth.application.port.PendingSignInRepository
import io.projectmagnest.core.auth.application.port.RecoveryCodeRepository
import io.projectmagnest.core.auth.application.port.SecondFactorRepository
import io.projectmagnest.core.auth.application.port.WebSessionRepository
import io.projectmagnest.core.auth.domain.LoginKey
import io.projectmagnest.core.users.api.UserId
import org.springframework.transaction.annotation.Transactional

/**
 * Removes everything auth keeps for an account that is removed for good (CORE-USER-10, 30 days after deletion):
 * sessions, open code steps, the second factor, recovery codes and counts of wrong attempts. Joins the caller's
 * transaction.
 */
open class ForgetAccountUseCase(
    private val sessions: WebSessionRepository,
    private val pendingSignIns: PendingSignInRepository,
    private val secondFactors: SecondFactorRepository,
    private val recoveryCodes: RecoveryCodeRepository,
    private val failedSignIns: FailedSignInStore,
) {
    @Transactional
    open fun execute(user: UserId) {
        sessions.deleteByUserExcept(user.value, keep = null)
        pendingSignIns.deleteByUser(user.value)
        recoveryCodes.deleteAll(user.value)
        secondFactors.delete(user.value)
        failedSignIns.clearAll(LoginKey.forAccount(user.value))
        failedSignIns.clearAll(LoginKey.forSecondFactor(user.value))
    }
}
