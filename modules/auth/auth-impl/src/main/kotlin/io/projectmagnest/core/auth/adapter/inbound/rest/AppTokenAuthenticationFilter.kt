package io.projectmagnest.core.auth.adapter.inbound.rest

import io.projectmagnest.core.auth.api.HttpsRequirement
import io.projectmagnest.core.auth.api.MagnestPrincipal
import io.projectmagnest.core.auth.application.usecase.AuthenticateAppTokenUseCase
import io.projectmagnest.core.auth.domain.AppTokenInvalidException
import io.projectmagnest.core.auth.domain.HttpsRequiredException
import jakarta.servlet.FilterChain
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken
import org.springframework.security.core.context.SecurityContextHolder
import org.springframework.web.filter.OncePerRequestFilter
import org.springframework.web.servlet.HandlerExceptionResolver

/**
 * Signs in requests of apps and extensions that carry `Authorization: Bearer <token>` (CORE-AUTH-7). Part of the
 * security filter chain only (created in `SecurityConfiguration`, not a bean).
 *
 * - A request with an `Authorization` header is never signed in by a cookie ([WebSessionAuthenticationFilter] skips
 *   it): the header wins, and a token that does not work is never replaced by a browser session.
 * - A token that does not work answers `401 auth.token-invalid` at once, as a problem; never a redirect.
 * - On a public server a token over plain HTTP is refused with `403 auth.https-required`, as passwords are.
 * - The principal has no roles: admin features are never open to tokens. What a token may call is decided by
 *   `AppTokenAuthorization`.
 */
class AppTokenAuthenticationFilter(
    private val authenticate: AuthenticateAppTokenUseCase,
    private val httpsRequirement: HttpsRequirement,
    private val errors: HandlerExceptionResolver,
) : OncePerRequestFilter() {
    override fun doFilterInternal(
        request: HttpServletRequest,
        response: HttpServletResponse,
        filterChain: FilterChain,
    ) {
        val failure = BearerToken.read(request)?.let { signIn(it, request) }
        if (failure == null) {
            filterChain.doFilter(request, response)
        } else {
            errors.resolveException(request, response, null, failure)
        }
    }

    /** Signs the token's user in for this request; answers why not, if it does not work. */
    private fun signIn(
        token: String,
        request: HttpServletRequest,
    ): RuntimeException? {
        val httpsMissing = httpsRequirement.requiresHttps() && !request.isSecure
        val authenticated = if (httpsMissing) null else authenticate.execute(token)
        if (authenticated != null) {
            val principal =
                MagnestPrincipal(
                    user = authenticated.user,
                    appTokenId = authenticated.token.id,
                    scopes = authenticated.token.scopes,
                )
            val context = SecurityContextHolder.createEmptyContext()
            context.authentication = UsernamePasswordAuthenticationToken.authenticated(principal, null, emptyList())
            SecurityContextHolder.setContext(context)
        }
        return when {
            httpsMissing -> HttpsRequiredException()
            authenticated == null -> AppTokenInvalidException()
            else -> null
        }
    }
}
