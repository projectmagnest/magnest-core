package io.projectmagnest.core.auth.config

import io.projectmagnest.core.auth.api.AppTokenEndpoint
import io.projectmagnest.core.auth.api.HttpsRequirement
import io.projectmagnest.core.auth.api.PublicEndpoint
import io.projectmagnest.core.auth.application.port.AccessTokenRepository
import io.projectmagnest.core.auth.application.port.AuthorizationCodeRepository
import io.projectmagnest.core.auth.application.port.UserActivity
import io.projectmagnest.core.auth.application.port.UserDirectory
import io.projectmagnest.core.auth.application.usecase.AuthenticateAppTokenUseCase
import io.projectmagnest.core.auth.application.usecase.ConnectAppUseCase
import io.projectmagnest.core.auth.application.usecase.CountFailedAttemptsUseCase
import io.projectmagnest.core.auth.application.usecase.CreateAppTokenUseCase
import io.projectmagnest.core.auth.application.usecase.ManageAppTokenUseCase
import io.projectmagnest.core.openapi.auth.api.AppTokenApi
import io.projectmagnest.core.openapi.auth.api.ConnectApi
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import java.time.Clock

/**
 * Wires connecting apps and browser extensions (CORE-AUTH-7): the connect page, the code exchange, tokens on
 * requests, and the endpoints of this context that apps may call.
 */
@Configuration(proxyBeanMethods = false)
class AppTokenConfiguration {
    @Bean
    fun connectAppUseCase(
        httpsRequirement: HttpsRequirement,
        codes: AuthorizationCodeRepository,
        clock: Clock,
    ) = ConnectAppUseCase(httpsRequirement, codes, clock)

    @Bean
    fun createAppTokenUseCase(
        httpsRequirement: HttpsRequirement,
        codes: AuthorizationCodeRepository,
        tokens: AccessTokenRepository,
        attempts: CountFailedAttemptsUseCase,
        users: UserDirectory,
        activity: UserActivity,
        clock: Clock,
    ) = CreateAppTokenUseCase(httpsRequirement, codes, tokens, attempts, users, activity, clock)

    @Bean
    fun authenticateAppTokenUseCase(
        tokens: AccessTokenRepository,
        users: UserDirectory,
        activity: UserActivity,
        clock: Clock,
    ) = AuthenticateAppTokenUseCase(tokens, users, activity, clock)

    @Bean
    fun manageAppTokenUseCase(tokens: AccessTokenRepository) = ManageAppTokenUseCase(tokens)

    /** The connect page shows which app asks before anyone may be signed in. */
    @Bean
    fun checkConnectRequestPublicEndpoint() = PublicEndpoint(ConnectApi.PATH_CHECK_CONNECT_REQUEST, "POST")

    /** The app exchanges its code itself, without cookies; the code and the PKCE verifier are the proof. */
    @Bean
    fun createAppTokenPublicEndpoint() = PublicEndpoint(AppTokenApi.PATH_CREATE_APP_TOKEN, "POST", cookieless = true)

    @Bean
    fun getCurrentAppTokenEndpoint() = AppTokenEndpoint(AppTokenApi.PATH_GET_CURRENT_APP_TOKEN, "GET", scope = null)

    @Bean
    fun revokeCurrentAppTokenEndpoint() =
        AppTokenEndpoint(AppTokenApi.PATH_REVOKE_CURRENT_APP_TOKEN, "DELETE", scope = null)
}
