package io.projectmagnest.core.testing

import io.projectmagnest.core.auth.api.PublicEndpoint
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.context.annotation.Bean
import org.springframework.http.HttpMethod
import org.springframework.http.HttpStatus
import org.springframework.security.authentication.AuthenticationManager
import org.springframework.security.authentication.ProviderNotFoundException
import org.springframework.security.config.annotation.web.builders.HttpSecurity
import org.springframework.security.web.SecurityFilterChain
import org.springframework.security.web.authentication.HttpStatusEntryPoint
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher

/**
 * Security for component tests, where the auth module is not present. It follows the same contract as the real
 * configuration in auth-impl: [PublicEndpoint] beans are open, every other request needs a signed-in user
 * (`/api/v1/admin/` paths: with the Admin role), and CSRF is on (single-page-app mode, like the real one) except for
 * [PublicEndpoint.cookieless] endpoints. App tokens (`AppTokenEndpoint`) are not checked here; auth's component
 * tests and the integration tests cover them. Use `@WithMockUser` (spring-security-test) for endpoints that need a
 * user and `with(csrf())` for state-changing requests. Like auth's, it refuses Spring Security's password check, so
 * Spring Boot creates no generated user.
 */
@TestConfiguration(proxyBeanMethods = false)
class ComponentTestSecurityConfiguration {
    @Bean
    fun componentTestNoPasswordAuthentication(): AuthenticationManager =
        AuthenticationManager {
            throw ProviderNotFoundException(
                "Magnest does not use Spring Security's password check.",
            )
        }

    @Bean
    fun componentTestSecurityFilterChain(
        http: HttpSecurity,
        publicEndpoints: List<PublicEndpoint>,
    ): SecurityFilterChain =
        http
            .authorizeHttpRequests { auth ->
                publicEndpoints.forEach { endpoint ->
                    val matcher =
                        PathPatternRequestMatcher
                            .withDefaults()
                            .matcher(endpoint.method?.let(HttpMethod::valueOf), endpoint.pathPattern)
                    auth.requestMatchers(matcher).permitAll()
                }
                // Like auth's rules: user management needs the Admin role.
                auth
                    .requestMatchers(PathPatternRequestMatcher.withDefaults().matcher("/api/v1/admin/**"))
                    .hasRole("ADMIN")
                auth.anyRequest().authenticated()
            }.exceptionHandling { it.authenticationEntryPoint(HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)) }
            .csrf { csrf ->
                csrf.spa()
                // Like auth's: endpoints apps call without cookies need no CSRF token.
                publicEndpoints.filter { it.cookieless }.forEach { endpoint ->
                    csrf.ignoringRequestMatchers(
                        PathPatternRequestMatcher
                            .withDefaults()
                            .matcher(endpoint.method?.let(HttpMethod::valueOf), endpoint.pathPattern),
                    )
                }
            }.build()
}
