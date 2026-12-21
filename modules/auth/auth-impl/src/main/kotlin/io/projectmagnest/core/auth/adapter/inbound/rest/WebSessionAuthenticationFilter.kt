package io.projectmagnest.core.auth.adapter.inbound.rest

import io.projectmagnest.core.auth.api.MagnestPrincipal
import io.projectmagnest.core.auth.application.usecase.AuthenticateWebSessionResult
import io.projectmagnest.core.auth.application.usecase.AuthenticateWebSessionUseCase
import jakarta.servlet.FilterChain
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.http.HttpHeaders
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken
import org.springframework.security.core.authority.SimpleGrantedAuthority
import org.springframework.security.core.context.SecurityContextHolder
import org.springframework.web.filter.OncePerRequestFilter

/**
 * Signs in requests that carry a valid session cookie. Part of the security filter chain only (created in
 * `SecurityConfiguration`, not a bean, so the servlet container does not run it twice).
 *
 * Authorities: `ROLE_ADMIN`, `ROLE_MEMBER`.
 */
class WebSessionAuthenticationFilter(
    private val authenticate: AuthenticateWebSessionUseCase,
) : OncePerRequestFilter() {
    override fun doFilterInternal(
        request: HttpServletRequest,
        response: HttpServletResponse,
        filterChain: FilterChain,
    ) {
        // A request with an Authorization header is an app's; its cookie is never read (AppTokenAuthenticationFilter).
        val cookie = if (BearerToken.isPresent(request)) null else SessionCookies.read(request)
        if (cookie != null) {
            when (val result = authenticate.execute(cookie)) {
                is AuthenticateWebSessionResult.SignedIn -> {
                    signIn(result)
                    if (result.renewed) {
                        response.addHeader(
                            HttpHeaders.SET_COOKIE,
                            SessionCookies.renew(cookie, request.isSecure).toSetCookieHeader(),
                        )
                    }
                }

                AuthenticateWebSessionResult.Ended, AuthenticateWebSessionResult.SignedOut -> {
                    response.addHeader(
                        HttpHeaders.SET_COOKIE,
                        SessionCookies.clear(request.isSecure).toSetCookieHeader(),
                    )
                }
            }
        }
        filterChain.doFilter(request, response)
    }

    private fun signIn(result: AuthenticateWebSessionResult.SignedIn) {
        val principal = MagnestPrincipal(result.user, result.sessionId)
        val authorities = result.user.roles.map { SimpleGrantedAuthority("ROLE_${it.name}") }
        val context = SecurityContextHolder.createEmptyContext()
        context.authentication = UsernamePasswordAuthenticationToken.authenticated(principal, null, authorities)
        SecurityContextHolder.setContext(context)
    }
}
