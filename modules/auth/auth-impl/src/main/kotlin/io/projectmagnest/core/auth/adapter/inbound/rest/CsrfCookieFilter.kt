package io.projectmagnest.core.auth.adapter.inbound.rest

import jakarta.servlet.FilterChain
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.security.web.csrf.CsrfToken
import org.springframework.web.filter.OncePerRequestFilter

/**
 * Spring Security loads the CSRF token lazily, so a page that only reads would never receive the `XSRF-TOKEN`
 * cookie. Reading the token here makes every response carry it, and the web app can send it on its first change.
 */
class CsrfCookieFilter : OncePerRequestFilter() {
    override fun doFilterInternal(
        request: HttpServletRequest,
        response: HttpServletResponse,
        filterChain: FilterChain,
    ) {
        // Apps and extensions get no cookies (CORE-AUTH-7).
        if (!BearerToken.isPresent(request)) (request.getAttribute(CsrfToken::class.java.name) as? CsrfToken)?.token
        filterChain.doFilter(request, response)
    }
}
