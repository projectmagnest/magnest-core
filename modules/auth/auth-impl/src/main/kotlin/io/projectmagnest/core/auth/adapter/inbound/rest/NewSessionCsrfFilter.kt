package io.projectmagnest.core.auth.adapter.inbound.rest

import jakarta.servlet.FilterChain
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import jakarta.servlet.http.HttpServletResponseWrapper
import org.springframework.http.HttpHeaders
import org.springframework.security.web.csrf.CsrfTokenRepository
import org.springframework.web.filter.OncePerRequestFilter

/**
 * Gives the browser a new CSRF token when a response starts a new session (signing in, joining, the first
 * admin), as Spring's own sign-in would: a token planted in the browser before signing in is worthless after it.
 *
 * Only then: the requests of a signed-in browser keep their token (see `SecurityConfiguration`). A new session is a
 * `magnest_session` cookie with a value the request did not carry; renewing the same cookie does not count.
 */
class NewSessionCsrfFilter(
    private val tokens: CsrfTokenRepository,
) : OncePerRequestFilter() {
    override fun doFilterInternal(
        request: HttpServletRequest,
        response: HttpServletResponse,
        filterChain: FilterChain,
    ) {
        val sessionBefore = SessionCookies.read(request)
        val watched =
            object : HttpServletResponseWrapper(response) {
                private var renewed = false

                override fun addHeader(
                    name: String,
                    value: String?,
                ) {
                    super.addHeader(name, value)
                    renewOnNewSession(name, value)
                }

                override fun setHeader(
                    name: String,
                    value: String?,
                ) {
                    super.setHeader(name, value)
                    renewOnNewSession(name, value)
                }

                private fun renewOnNewSession(
                    name: String,
                    value: String?,
                ) {
                    if (renewed || !name.equals(HttpHeaders.SET_COOKIE, ignoreCase = true)) return
                    val prefix = "${SessionCookies.NAME}="
                    val session = value?.takeIf { it.startsWith(prefix) }?.substringAfter('=')?.substringBefore(';')
                    if (!session.isNullOrEmpty() && session != sessionBefore) {
                        renewed = true
                        tokens.saveToken(tokens.generateToken(request), request, response)
                    }
                }
            }
        filterChain.doFilter(request, watched)
    }
}
