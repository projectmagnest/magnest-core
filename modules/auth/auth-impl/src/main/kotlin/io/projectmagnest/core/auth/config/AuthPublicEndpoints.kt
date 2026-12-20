package io.projectmagnest.core.auth.config

import io.projectmagnest.core.auth.api.PublicEndpoint
import io.projectmagnest.core.openapi.auth.api.AuthApi
import io.projectmagnest.core.openapi.auth.api.JoinApi
import io.projectmagnest.core.openapi.auth.api.PasswordApi
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

/** The auth context's endpoints that need no sign-in. Everything else under /api does. */
@Configuration(proxyBeanMethods = false)
class AuthPublicEndpoints {
    /** Nobody is signed in before signing in; the use case checks HTTPS and slows down guessing. */
    @Bean
    fun signInPublicEndpoint() = PublicEndpoint(AuthApi.PATH_SIGN_IN, "POST")

    /** The code step; it needs the sign-in cookie from a right password (CORE-AUTH-5). */
    @Bean
    fun signInWithSecondFactorPublicEndpoint() = PublicEndpoint(AuthApi.PATH_SIGN_IN_WITH_SECOND_FACTOR, "POST")

    @Bean
    fun signInWithRecoveryCodePublicEndpoint() = PublicEndpoint(AuthApi.PATH_SIGN_IN_WITH_RECOVERY_CODE, "POST")

    /** Someone who forgot their password; the 256-bit token in the body is the proof (CORE-AUTH-10). */
    @Bean
    fun checkResetLinkPublicEndpoint() = PublicEndpoint(PasswordApi.PATH_CHECK_RESET_LINK, "POST")

    @Bean
    fun resetPasswordPublicEndpoint() = PublicEndpoint(PasswordApi.PATH_RESET_PASSWORD, "POST")

    /** The invited person has no account yet; the 256-bit token in the body is the proof (CORE-USER-2). */
    @Bean
    fun checkInvitationPublicEndpoint() = PublicEndpoint(JoinApi.PATH_CHECK_INVITATION, "POST")

    @Bean
    fun joinPublicEndpoint() = PublicEndpoint(JoinApi.PATH_JOIN, "POST")
}
