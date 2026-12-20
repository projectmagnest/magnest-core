package io.projectmagnest.core.auth.config

import io.projectmagnest.core.auth.adapter.inbound.rest.CsrfCookieFilter
import io.projectmagnest.core.auth.adapter.inbound.rest.NewSessionCsrfFilter
import io.projectmagnest.core.auth.adapter.inbound.rest.WebSessionAuthenticationFilter
import io.projectmagnest.core.auth.api.PublicEndpoint
import io.projectmagnest.core.auth.application.usecase.AuthenticateWebSessionUseCase
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.http.HttpMethod
import org.springframework.http.HttpStatus
import org.springframework.security.authentication.AuthenticationManager
import org.springframework.security.authentication.ProviderNotFoundException
import org.springframework.security.config.annotation.web.builders.HttpSecurity
import org.springframework.security.config.http.SessionCreationPolicy
import org.springframework.security.web.SecurityFilterChain
import org.springframework.security.web.authentication.AnonymousAuthenticationFilter
import org.springframework.security.web.authentication.HttpStatusEntryPoint
import org.springframework.security.web.authentication.session.NullAuthenticatedSessionStrategy
import org.springframework.security.web.csrf.CookieCsrfTokenRepository
import org.springframework.security.web.csrf.CsrfFilter
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher

/**
 * HTTP security of the whole server.
 *
 * - Paths under `/api`: only [PublicEndpoint]s declared by the modules are open; everything else needs a signed-in
 *   user and answers 401 otherwise. Paths under `/api/v1/admin/` (user management) need the Admin role, 403
 *   otherwise.
 * - Paths under `/actuator/health`: open, for the Docker health check.
 * - Everything else is the web app (static files and client routes): open, the web app itself asks the API.
 * - Signed in means: a valid `magnest_session` cookie ([WebSessionAuthenticationFilter]). Spring's own HTTP
 *   session is never created.
 * - CSRF: every state-changing request, public ones included, needs the token from the `XSRF-TOKEN` cookie in the
 *   `X-XSRF-TOKEN` header (Spring Security's single-page-app mode). The token stays the same for the browser: the
 *   session filter signs every request in, which Spring would otherwise take for a new sign-in and answer with a new
 *   token each time, so that a request the browser holds back for a moment (uploads) is refused. A new token comes
 *   only with a new session ([NewSessionCsrfFilter]).
 * - Spring Security's own password check is not used: [noPasswordAuthentication] refuses it.
 */
@Configuration(proxyBeanMethods = false)
class SecurityConfiguration {
    /**
     * Magnest checks passwords itself (sign-in use cases, Argon2id, slowing down guessing). Without any
     * `AuthenticationManager`, Spring Boot would create an in-memory user `user` with a random password and log it
     * on every start: a second way in, if form login or HTTP Basic were ever switched on. This one refuses every
     * request to check a password, and its presence makes Spring Boot leave that user out.
     */
    @Bean
    fun noPasswordAuthentication(): AuthenticationManager =
        AuthenticationManager {
            throw ProviderNotFoundException(
                "Magnest does not use Spring Security's password check.",
            )
        }

    @Bean
    fun securityFilterChain(
        http: HttpSecurity,
        publicEndpoints: List<PublicEndpoint>,
        authenticateWebSession: AuthenticateWebSessionUseCase,
    ): SecurityFilterChain {
        val paths = PathPatternRequestMatcher.withDefaults()
        val csrfTokens = CookieCsrfTokenRepository.withHttpOnlyFalse()
        return http
            .authorizeHttpRequests { auth ->
                publicEndpoints.forEach { endpoint ->
                    auth
                        .requestMatchers(
                            paths.matcher(endpoint.method?.let(HttpMethod::valueOf), endpoint.pathPattern),
                        ).permitAll()
                }
                // User management: admins only, whatever the controller checks itself (CORE-USER-4).
                auth.requestMatchers(paths.matcher("/api/v1/admin/**")).hasRole("ADMIN")
                auth.requestMatchers(paths.matcher("/api/**")).authenticated()
                auth.requestMatchers(paths.matcher("/actuator/health/**")).permitAll()
                auth.requestMatchers(paths.matcher("/actuator/**")).denyAll()
                auth.anyRequest().permitAll()
            }.addFilterBefore(
                WebSessionAuthenticationFilter(authenticateWebSession),
                AnonymousAuthenticationFilter::class.java,
            ).addFilterAfter(CsrfCookieFilter(), CsrfFilter::class.java)
            .addFilterAfter(NewSessionCsrfFilter(csrfTokens), WebSessionAuthenticationFilter::class.java)
            .sessionManagement { it.sessionCreationPolicy(SessionCreationPolicy.STATELESS) }
            .exceptionHandling { it.authenticationEntryPoint(HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)) }
            .csrf {
                it.spa()
                it.csrfTokenRepository(csrfTokens)
                it.sessionAuthenticationStrategy(NullAuthenticatedSessionStrategy())
            }.formLogin { it.disable() }
            .httpBasic { it.disable() }
            .logout { it.disable() }
            .requestCache { it.disable() }
            .build()
    }
}
