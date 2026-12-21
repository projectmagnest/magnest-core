package io.projectmagnest.core.auth.config

import io.projectmagnest.core.auth.api.HttpsRequirement
import io.projectmagnest.core.auth.application.port.AccessTokenRepository
import io.projectmagnest.core.auth.application.port.AuthorizationCodeRepository
import io.projectmagnest.core.auth.application.port.FailedSignInStore
import io.projectmagnest.core.auth.application.port.PasswordChecker
import io.projectmagnest.core.auth.application.port.PendingSignInRepository
import io.projectmagnest.core.auth.application.port.RecoveryCodeRepository
import io.projectmagnest.core.auth.application.port.SecondFactorRepository
import io.projectmagnest.core.auth.application.port.SecretCipher
import io.projectmagnest.core.auth.application.port.UserActivity
import io.projectmagnest.core.auth.application.port.UserDirectory
import io.projectmagnest.core.auth.application.port.WebSessionRepository
import io.projectmagnest.core.auth.application.usecase.AuthenticateWebSessionUseCase
import io.projectmagnest.core.auth.application.usecase.CleanUpSignInDataUseCase
import io.projectmagnest.core.auth.application.usecase.CompleteSignInUseCase
import io.projectmagnest.core.auth.application.usecase.ConfirmPasswordUseCase
import io.projectmagnest.core.auth.application.usecase.CountFailedAttemptsUseCase
import io.projectmagnest.core.auth.application.usecase.EndWebSessionUseCase
import io.projectmagnest.core.auth.application.usecase.SignInUseCase
import io.projectmagnest.core.auth.application.usecase.SignOutEverywhereUseCase
import io.projectmagnest.core.auth.application.usecase.StartWebSessionUseCase
import io.projectmagnest.core.auth.application.usecase.VerifySecondFactorUseCase
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import java.time.Clock

/**
 * Wires the auth context: sessions and signing in. Domain and application classes are plain Kotlin and created here;
 * the signed-in user's own security settings are in [AccountSecurityConfiguration].
 */
@Configuration(proxyBeanMethods = false)
class AuthModuleConfiguration {
    @Bean
    fun startWebSessionUseCase(
        repository: WebSessionRepository,
        activity: UserActivity,
        clock: Clock,
    ) = StartWebSessionUseCase(repository, activity, clock)

    @Bean
    fun authenticateWebSessionUseCase(
        repository: WebSessionRepository,
        users: UserDirectory,
        activity: UserActivity,
        clock: Clock,
    ) = AuthenticateWebSessionUseCase(repository, users, activity, clock)

    @Bean
    fun signOutEverywhereUseCase(
        sessions: WebSessionRepository,
        pendingSignIns: PendingSignInRepository,
        tokens: AccessTokenRepository,
        codes: AuthorizationCodeRepository,
    ) = SignOutEverywhereUseCase(sessions, pendingSignIns, tokens, codes)

    @Bean
    fun endWebSessionUseCase(repository: WebSessionRepository) = EndWebSessionUseCase(repository)

    @Bean
    fun countFailedAttemptsUseCase(
        failedSignIns: FailedSignInStore,
        clock: Clock,
    ) = CountFailedAttemptsUseCase(failedSignIns, clock)

    @Bean
    fun confirmPasswordUseCase(
        passwords: PasswordChecker,
        attempts: CountFailedAttemptsUseCase,
    ) = ConfirmPasswordUseCase(passwords, attempts)

    @Bean
    fun verifySecondFactorUseCase(
        secondFactors: SecondFactorRepository,
        recoveryCodes: RecoveryCodeRepository,
        cipher: SecretCipher,
        clock: Clock,
    ) = VerifySecondFactorUseCase(secondFactors, recoveryCodes, cipher, clock)

    @Bean
    fun signInUseCase(
        httpsRequirement: HttpsRequirement,
        passwords: PasswordChecker,
        attempts: CountFailedAttemptsUseCase,
        secondFactors: SecondFactorRepository,
        pendingSignIns: PendingSignInRepository,
        startWebSession: StartWebSessionUseCase,
        clock: Clock,
    ) = SignInUseCase(httpsRequirement, passwords, attempts, secondFactors, pendingSignIns, startWebSession, clock)

    @Bean
    fun completeSignInUseCase(
        httpsRequirement: HttpsRequirement,
        pendingSignIns: PendingSignInRepository,
        attempts: CountFailedAttemptsUseCase,
        verify: VerifySecondFactorUseCase,
        users: UserDirectory,
        startWebSession: StartWebSessionUseCase,
        clock: Clock,
    ) = CompleteSignInUseCase(httpsRequirement, pendingSignIns, attempts, verify, users, startWebSession, clock)

    @Bean
    fun cleanUpSignInDataUseCase(
        sessions: WebSessionRepository,
        failedSignIns: FailedSignInStore,
        pendingSignIns: PendingSignInRepository,
        tokens: AccessTokenRepository,
        codes: AuthorizationCodeRepository,
        clock: Clock,
    ) = CleanUpSignInDataUseCase(sessions, failedSignIns, pendingSignIns, tokens, codes, clock)
}
