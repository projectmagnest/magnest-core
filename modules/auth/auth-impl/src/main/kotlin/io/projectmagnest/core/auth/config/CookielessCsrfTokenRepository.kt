package io.projectmagnest.core.auth.config

import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.security.web.csrf.CsrfToken
import org.springframework.security.web.csrf.CsrfTokenRepository
import org.springframework.security.web.util.matcher.RequestMatcher

/**
 * The browser's CSRF token repository, except that requests of apps ([cookieless]: a bearer token, the code exchange,
 * the identity proof) never get the `XSRF-TOKEN` cookie: apps get no cookies at all (CORE-AUTH-7).
 */
class CookielessCsrfTokenRepository(
    private val delegate: CsrfTokenRepository,
    private val cookieless: RequestMatcher,
) : CsrfTokenRepository by delegate {
    override fun saveToken(
        token: CsrfToken?,
        request: HttpServletRequest,
        response: HttpServletResponse,
    ) {
        if (!cookieless.matches(request)) delegate.saveToken(token, request, response)
    }
}
