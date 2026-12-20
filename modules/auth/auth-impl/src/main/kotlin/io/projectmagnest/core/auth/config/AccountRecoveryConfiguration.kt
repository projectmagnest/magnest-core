package io.projectmagnest.core.auth.config

import io.projectmagnest.core.auth.api.HttpsRequirement
import io.projectmagnest.core.auth.application.port.FailedSignInStore
import io.projectmagnest.core.auth.application.port.PendingSignInRepository
import io.projectmagnest.core.auth.application.port.RecoveryCodeRepository
import io.projectmagnest.core.auth.application.port.SecondFactorRepository
import io.projectmagnest.core.auth.application.port.WebSessionRepository
import io.projectmagnest.core.auth.application.usecase.ResetPasswordWithLinkUseCase
import io.projectmagnest.core.auth.application.usecase.SeeAccountNoticesUseCase
import io.projectmagnest.core.auth.application.usecase.TurnOffSecondFactorForUserUseCase
import io.projectmagnest.core.users.api.AccountRecoveryFacade
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

/** Wires getting back into an account: reset links, the server command's second factor reset, notices. */
@Configuration(proxyBeanMethods = false)
class AccountRecoveryConfiguration {
    @Bean
    fun resetPasswordWithLinkUseCase(
        recovery: AccountRecoveryFacade,
        httpsRequirement: HttpsRequirement,
        sessions: WebSessionRepository,
        pendingSignIns: PendingSignInRepository,
        failedSignIns: FailedSignInStore,
        secondFactors: SecondFactorRepository,
    ) = ResetPasswordWithLinkUseCase(recovery, httpsRequirement, sessions, pendingSignIns, failedSignIns, secondFactors)

    @Bean
    fun turnOffSecondFactorForUserUseCase(
        secondFactors: SecondFactorRepository,
        recoveryCodes: RecoveryCodeRepository,
        recovery: AccountRecoveryFacade,
    ) = TurnOffSecondFactorForUserUseCase(secondFactors, recoveryCodes, recovery)

    @Bean
    fun seeAccountNoticesUseCase(recovery: AccountRecoveryFacade) = SeeAccountNoticesUseCase(recovery)
}
