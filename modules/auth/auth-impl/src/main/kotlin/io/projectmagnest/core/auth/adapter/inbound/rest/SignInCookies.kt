package io.projectmagnest.core.auth.adapter.inbound.rest

import io.projectmagnest.core.auth.domain.PendingSignIn
import io.projectmagnest.core.auth.domain.SessionToken
import jakarta.servlet.http.HttpServletRequest
import org.springframework.http.ResponseCookie
import java.time.Duration

/**
 * The short-lived cookie between a right password and the second factor code (CORE-AUTH-5). Sent only to the
 * sign-in endpoints, never by other sites (`SameSite=Strict`), unreadable for scripts.
 */
object SignInCookies {
    const val NAME = "magnest_sign_in"
    private const val PATH = "/api/v1/auth/sign-in"

    fun issue(
        token: SessionToken,
        secure: Boolean,
    ): String = cookie(token.value, PendingSignIn.LIFETIME, secure)

    fun clear(secure: Boolean): String = cookie("", Duration.ZERO, secure)

    fun read(request: HttpServletRequest): String? = request.cookies?.firstOrNull { it.name == NAME }?.value

    private fun cookie(
        value: String,
        maxAge: Duration,
        secure: Boolean,
    ): String =
        ResponseCookie
            .from(NAME, value)
            .path(PATH)
            .maxAge(maxAge)
            .httpOnly(true)
            .secure(secure)
            .sameSite("Strict")
            .build()
            .toString()
}
