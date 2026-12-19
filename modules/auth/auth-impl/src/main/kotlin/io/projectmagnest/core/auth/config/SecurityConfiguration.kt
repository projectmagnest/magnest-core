package io.projectmagnest.core.auth.config

import io.projectmagnest.core.auth.api.PublicEndpoint
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.http.HttpMethod
import org.springframework.http.HttpStatus
import org.springframework.security.config.annotation.web.builders.HttpSecurity
import org.springframework.security.web.SecurityFilterChain
import org.springframework.security.web.authentication.HttpStatusEntryPoint
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher

/**
 * HTTP security of the whole server.
 *
 * - Paths under `/api`: only [PublicEndpoint]s declared by the modules are open; everything else needs a signed-in
 *   user and answers 401 otherwise.
 * - Paths under `/actuator/health`: open, for the Docker health check.
 * - Everything else is the web app (static files and client routes): open, the web app itself asks the API.
 *
 * Sign-in (sessions, access tokens) is not built yet; see modules/auth/docs/index.md.
 */
@Configuration(proxyBeanMethods = false)
class SecurityConfiguration {
    @Bean
    fun securityFilterChain(
        http: HttpSecurity,
        publicEndpoints: List<PublicEndpoint>,
    ): SecurityFilterChain {
        val paths = PathPatternRequestMatcher.withDefaults()
        return http
            .authorizeHttpRequests { auth ->
                publicEndpoints.forEach { endpoint ->
                    auth
                        .requestMatchers(
                            paths.matcher(endpoint.method?.let(HttpMethod::valueOf), endpoint.pathPattern),
                        ).permitAll()
                }
                auth.requestMatchers(paths.matcher("/api/**")).authenticated()
                auth.requestMatchers(paths.matcher("/actuator/health/**")).permitAll()
                auth.requestMatchers(paths.matcher("/actuator/**")).denyAll()
                auth.anyRequest().permitAll()
            }.exceptionHandling { it.authenticationEntryPoint(HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)) }
            // No state-changing endpoints exist yet. CSRF protection is decided with web sessions (CORE-AUTH-3).
            .csrf { it.disable() }
            .build()
    }
}
