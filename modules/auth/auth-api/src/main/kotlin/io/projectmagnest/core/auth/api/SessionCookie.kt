package io.projectmagnest.core.auth.api

import java.time.Duration

/**
 * The cookie that keeps a browser signed in. Its attributes are owned by the auth context; other contexts only
 * send [toSetCookieHeader] as a `Set-Cookie` header.
 */
data class SessionCookie(
    val name: String,
    val value: String,
    val maxAge: Duration,
    val secure: Boolean,
) {
    /** HttpOnly (scripts cannot read it), SameSite=Lax (not sent by other sites' forms), whole server. */
    fun toSetCookieHeader(): String =
        buildString {
            append("$name=$value; Path=/; Max-Age=${maxAge.toSeconds()}; HttpOnly; SameSite=Lax")
            if (secure) append("; Secure")
        }

    override fun toString(): String = "SessionCookie(name=$name, value=***, maxAge=$maxAge, secure=$secure)"
}
