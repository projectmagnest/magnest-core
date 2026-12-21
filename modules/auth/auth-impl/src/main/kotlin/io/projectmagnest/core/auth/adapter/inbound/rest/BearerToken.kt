package io.projectmagnest.core.auth.adapter.inbound.rest

import jakarta.servlet.http.HttpServletRequest
import org.springframework.http.HttpHeaders

/** The `Authorization: Bearer <token>` header of apps and extensions (CORE-AUTH-7). */
internal object BearerToken {
    private const val SCHEME = "Bearer "

    /** Whether the request carries an `Authorization` header at all; then it is never signed in by a cookie. */
    fun isPresent(request: HttpServletRequest): Boolean = request.getHeader(HttpHeaders.AUTHORIZATION) != null

    /** The token, or `null` when the header is missing; an empty string when it is not a bearer token. */
    fun read(request: HttpServletRequest): String? {
        val header = request.getHeader(HttpHeaders.AUTHORIZATION) ?: return null
        return if (header.regionMatches(0, SCHEME, 0, SCHEME.length, ignoreCase = true)) {
            header.substring(SCHEME.length).trim()
        } else {
            ""
        }
    }
}
