package io.projectmagnest.core.auth.adapter.inbound.rest

import io.projectmagnest.core.auth.api.SessionCookie
import io.projectmagnest.core.auth.domain.SessionToken
import io.projectmagnest.core.auth.domain.WebSession
import jakarta.servlet.http.HttpServletRequest
import java.time.Duration

/** Name and attributes of the session cookie. */
object SessionCookies {
    const val NAME = "magnest_session"

    fun issue(
        token: SessionToken,
        secure: Boolean,
    ): SessionCookie = SessionCookie(NAME, token.value, WebSession.IDLE_TIMEOUT, secure)

    /** Renews the browser's copy of an existing cookie for another 30 days. */
    fun renew(
        value: String,
        secure: Boolean,
    ): SessionCookie = SessionCookie(NAME, value, WebSession.IDLE_TIMEOUT, secure)

    fun clear(secure: Boolean): SessionCookie = SessionCookie(NAME, "", Duration.ZERO, secure)

    fun read(request: HttpServletRequest): String? = request.cookies?.firstOrNull { it.name == NAME }?.value
}
