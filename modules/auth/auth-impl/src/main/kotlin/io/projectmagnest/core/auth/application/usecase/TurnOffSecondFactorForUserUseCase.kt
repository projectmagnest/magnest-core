package io.projectmagnest.core.auth.application.usecase

import io.projectmagnest.core.auth.application.port.RecoveryCodeRepository
import io.projectmagnest.core.auth.application.port.SecondFactorRepository
import io.projectmagnest.core.users.api.AccountNoticeKind
import io.projectmagnest.core.users.api.AccountRecoveryFacade
import io.projectmagnest.core.users.api.UserId
import org.springframework.transaction.annotation.Transactional

/**
 * Turns a user's second factor off without their password or a code: for the server command (CORE-AUTH-12) and later
 * an admin (CORE-USER-8). The user gets a notice after the next sign-in. A secret still being added is removed
 * without a notice. Every browser, app and extension of the user is signed out.
 */
open class TurnOffSecondFactorForUserUseCase(
    private val secondFactors: SecondFactorRepository,
    private val recoveryCodes: RecoveryCodeRepository,
    private val recovery: AccountRecoveryFacade,
    private val signOut: SignOutEverywhereUseCase,
) {
    @Transactional
    open fun execute(userId: UserId): Boolean {
        val wasOn = secondFactors.lock(userId.value)?.enabled == true
        recoveryCodes.deleteAll(userId.value)
        secondFactors.delete(userId.value)
        if (wasOn) recovery.addNotice(userId, AccountNoticeKind.SECOND_FACTOR_OFF)
        signOut.execute(userId)
        return wasOn
    }
}
