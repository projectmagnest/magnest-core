package io.projectmagnest.core.auth.config

import io.projectmagnest.core.auth.api.HttpsRequirement
import io.projectmagnest.core.auth.application.port.FailedSignInStore
import io.projectmagnest.core.auth.application.port.PendingSignInRepository
import io.projectmagnest.core.auth.application.port.RecoveryCodeRepository
import io.projectmagnest.core.auth.application.port.SecondFactorRepository
import io.projectmagnest.core.auth.application.port.WebSessionRepository
import io.projectmagnest.core.auth.application.usecase.ForgetAccountUseCase
import io.projectmagnest.core.auth.application.usecase.JoinUseCase
import io.projectmagnest.core.auth.application.usecase.ListSecondFactorsUseCase
import io.projectmagnest.core.auth.application.usecase.ResetPasswordWithLinkUseCase
import io.projectmagnest.core.auth.application.usecase.SeeAccountNoticesUseCase
import io.projectmagnest.core.auth.application.usecase.SignOutEverywhereUseCase
import io.projectmagnest.core.auth.application.usecase.StartWebSessionUseCase
import io.projectmagnest.core.auth.application.usecase.TurnOffSecondFactorForUserUseCase
import io.projectmagnest.core.users.api.AccountRecoveryFacade
import io.projectmagnest.core.users.api.InvitationsFacade
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

/**
 * Wires getting into an account: joining with an invitation, reset links, turning off someone's second factor (server
 * command and admins), notices; and forgetting an account removed for good.
 */
@Configuration(proxyBeanMethods = false)
class AccountRecoveryConfiguration {
    @Bean
    fun resetPasswordWithLinkUseCase(
        recovery: AccountRecoveryFacade,
        httpsRequirement: HttpsRequirement,
        signOut: SignOutEverywhereUseCase,
        failedSignIns: FailedSignInStore,
        secondFactors: SecondFactorRepository,
    ) = ResetPasswordWithLinkUseCase(recovery, httpsRequirement, signOut, failedSignIns, secondFactors)

    @Bean
    fun turnOffSecondFactorForUserUseCase(
        secondFactors: SecondFactorRepository,
        recoveryCodes: RecoveryCodeRepository,
        recovery: AccountRecoveryFacade,
        signOut: SignOutEverywhereUseCase,
    ) = TurnOffSecondFactorForUserUseCase(secondFactors, recoveryCodes, recovery, signOut)

    /** Since when second factors work, for admins (users-api `AccountAccess`, CORE-USER-8). */
    @Bean
    fun listSecondFactorsUseCase(secondFactors: SecondFactorRepository) = ListSecondFactorsUseCase(secondFactors)

    /** Removes what auth keeps for an account that is removed for good (CORE-USER-10). */
    @Bean
    fun forgetAccountUseCase(
        signOut: SignOutEverywhereUseCase,
        secondFactors: SecondFactorRepository,
        recoveryCodes: RecoveryCodeRepository,
        failedSignIns: FailedSignInStore,
    ) = ForgetAccountUseCase(signOut, secondFactors, recoveryCodes, failedSignIns)

    @Bean
    fun seeAccountNoticesUseCase(recovery: AccountRecoveryFacade) = SeeAccountNoticesUseCase(recovery)

    @Bean
    fun joinUseCase(
        invitations: InvitationsFacade,
        httpsRequirement: HttpsRequirement,
        startWebSession: StartWebSessionUseCase,
    ) = JoinUseCase(invitations, httpsRequirement, startWebSession)
}
