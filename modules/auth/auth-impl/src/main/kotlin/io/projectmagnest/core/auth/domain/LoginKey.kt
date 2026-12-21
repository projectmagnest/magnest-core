package io.projectmagnest.core.auth.domain

import java.security.MessageDigest
import java.util.HexFormat
import java.util.UUID

/**
 * What wrong attempts are counted for, together with the network address (CORE-AUTH-2): the account, so its
 * username and email address share one count, or, for a login that does not exist, a hash of what was typed. Unknown
 * logins are slowed down the same way, so the wait does not reveal which users exist.
 */
@JvmInline
value class LoginKey private constructor(
    val value: String,
) {
    override fun toString(): String = "LoginKey($value)"

    companion object {
        fun forAccount(userId: UUID): LoginKey = LoginKey("user:$userId")

        /** Wrong second factor and recovery codes have their own count (CORE-AUTH-2). */
        fun forSecondFactor(userId: UUID): LoginKey = LoginKey("second-factor:$userId")

        /**
         * Wrong codes in the app connect flow (CORE-AUTH-7), counted per network address only: the code is 256 random
         * bits, so this only stops someone hammering the endpoint.
         */
        fun forAppCode(): LoginKey = LoginKey("app-code")

        /** Typed logins are not stored as they are; only their hash, ignoring case and surrounding spaces. */
        fun forUnknownLogin(login: String): LoginKey {
            val digest =
                MessageDigest
                    .getInstance("SHA-256")
                    .digest(login.trim().lowercase().toByteArray(Charsets.UTF_8))
            return LoginKey("login:${HexFormat.of().formatHex(digest)}")
        }
    }
}
