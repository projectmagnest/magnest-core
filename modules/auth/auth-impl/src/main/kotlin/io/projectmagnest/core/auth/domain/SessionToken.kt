package io.projectmagnest.core.auth.domain

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

/** The secret value in the session cookie: 256 random bits, base64url. Only its [hash] is stored. */
class SessionToken private constructor(
    val value: String,
) {
    fun hash(): TokenHash = TokenHash(MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.US_ASCII)))

    override fun toString(): String = "SessionToken(***)"

    companion object {
        private const val RANDOM_BYTES = 32
        private val FORMAT = Regex("^[A-Za-z0-9_-]{43}$")
        private val random = SecureRandom()
        private val encoder = Base64.getUrlEncoder().withoutPadding()

        fun generate(): SessionToken =
            SessionToken(encoder.encodeToString(ByteArray(RANDOM_BYTES).also(random::nextBytes)))

        /** A token from a cookie, or `null` if it cannot be one (then nobody is signed in). */
        fun parse(raw: String?): SessionToken? = raw?.takeIf(FORMAT::matches)?.let(::SessionToken)
    }
}

/** SHA-256 of a [SessionToken]. A leaked database does not reveal the tokens. */
class TokenHash(
    val bytes: ByteArray,
) {
    override fun equals(other: Any?): Boolean = other is TokenHash && bytes.contentEquals(other.bytes)

    override fun hashCode(): Int = bytes.contentHashCode()

    override fun toString(): String = "TokenHash(***)"
}
