package io.projectmagnest.core.auth.config

import io.projectmagnest.core.auth.application.port.AccessTokenRepository
import io.projectmagnest.core.auth.application.port.PasswordChecker
import io.projectmagnest.core.auth.application.port.PendingSignInRepository
import io.projectmagnest.core.auth.application.port.RecoveryCodeRepository
import io.projectmagnest.core.auth.application.port.SecondFactorRepository
import io.projectmagnest.core.auth.application.port.SecretCipher
import io.projectmagnest.core.auth.application.port.WebSessionRepository
import io.projectmagnest.core.auth.application.usecase.ChangePasswordUseCase
import io.projectmagnest.core.auth.application.usecase.ConfirmPasswordUseCase
import io.projectmagnest.core.auth.application.usecase.CountFailedAttemptsUseCase
import io.projectmagnest.core.auth.application.usecase.ManageDevicesUseCase
import io.projectmagnest.core.auth.application.usecase.ManageSecondFactorUseCase
import io.projectmagnest.core.auth.application.usecase.SignOutEverywhereUseCase
import io.projectmagnest.core.auth.application.usecase.VerifySecondFactorUseCase
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import java.time.Clock

/** Wires the signed-in user's own security settings: second factor, recovery codes, password, devices. */
@Configuration(proxyBeanMethods = false)
class AccountSecurityConfiguration {
    @Bean
    fun manageSecondFactorUseCase(
        secondFactors: SecondFactorRepository,
        recoveryCodes: RecoveryCodeRepository,
        cipher: SecretCipher,
        confirmPassword: ConfirmPasswordUseCase,
        attempts: CountFailedAttemptsUseCase,
        verify: VerifySecondFactorUseCase,
        clock: Clock,
    ) = ManageSecondFactorUseCase(secondFactors, recoveryCodes, cipher, confirmPassword, attempts, verify, clock)

    @Bean
    fun changePasswordUseCase(
        confirmPassword: ConfirmPasswordUseCase,
        passwords: PasswordChecker,
        signOut: SignOutEverywhereUseCase,
    ) = ChangePasswordUseCase(confirmPassword, passwords, signOut)

    @Bean
    fun manageDevicesUseCase(
        sessions: WebSessionRepository,
        tokens: AccessTokenRepository,
        signOut: SignOutEverywhereUseCase,
    ) = ManageDevicesUseCase(sessions, tokens, signOut)
}
