package io.projectmagnest.core.auth.config

import io.projectmagnest.core.auth.api.AppTokenEndpoint
import io.projectmagnest.core.auth.api.MagnestPrincipal
import io.projectmagnest.core.auth.api.PublicEndpoint
import jakarta.servlet.http.HttpServletRequest
import org.springframework.http.HttpMethod
import org.springframework.security.authorization.AuthorizationDecision
import org.springframework.security.authorization.AuthorizationManager
import org.springframework.security.authorization.AuthorizationResult
import org.springframework.security.core.Authentication
import org.springframework.security.web.access.intercept.RequestAuthorizationContext
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher
import java.util.function.Supplier

/**
 * What a request with an app token may call (CORE-AUTH-7): public endpoints, and the [AppTokenEndpoint]s whose
 * permission the token has. Everything else is refused (`403 auth.scope-missing`), so an endpoint no module opened
 * for apps stays closed to them: admin features, the password, the second factor, devices, the profile. Paths under
 * `/api/v1/admin/` are refused even if a module declared them: admin features are never available to apps.
 */
class AppTokenAuthorization(
    publicEndpoints: List<PublicEndpoint>,
    appEndpoints: List<AppTokenEndpoint>,
) : AuthorizationManager<RequestAuthorizationContext> {
    private val paths = PathPatternRequestMatcher.withDefaults()
    private val open = publicEndpoints.map { paths.matcher(it.method?.let(HttpMethod::valueOf), it.pathPattern) }
    private val admin = paths.matcher("/api/v1/admin/**")
    private val forApps = appEndpoints.map { paths.matcher(HttpMethod.valueOf(it.method), it.pathPattern) to it.scope }

    override fun authorize(
        authentication: Supplier<out Authentication?>,
        context: RequestAuthorizationContext,
    ): AuthorizationResult {
        val request = context.request
        // Admin paths first: they stay closed to tokens even if a module declared one by mistake.
        val granted =
            !admin.matches(request) &&
                (open.any { it.matches(request) } || grantsApp(authentication.get(), request))
        return AuthorizationDecision(granted)
    }

    private fun grantsApp(
        authentication: Authentication?,
        request: HttpServletRequest,
    ): Boolean {
        val principal = authentication?.principal as? MagnestPrincipal
        return principal?.isAppToken == true &&
            forApps.any { (matcher, scope) -> matcher.matches(request) && (scope == null || scope in principal.scopes) }
    }
}
