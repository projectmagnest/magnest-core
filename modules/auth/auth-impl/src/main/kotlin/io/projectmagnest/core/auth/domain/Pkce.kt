package io.projectmagnest.core.auth.domain

import java.security.MessageDigest
import java.util.Base64

/** Proof Key for Code Exchange (RFC 7636), method S256 only. */
object Pkce {
    const val METHOD = "S256"
    private val CHALLENGE = Regex("^[A-Za-z0-9_-]{43}$")
    private val VERIFIER = Regex("^[A-Za-z0-9._~-]{43,128}$")

    /** A challenge is base64url (no padding) of a SHA-256: 43 characters. */
    fun isChallenge(value: String): Boolean = CHALLENGE.matches(value)

    /** Whether [verifier] is well-formed and its SHA-256 is [challenge]. Compared in constant time. */
    fun verifies(
        verifier: String,
        challenge: String,
    ): Boolean {
        if (!VERIFIER.matches(verifier)) return false
        val digest = MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII))
        val expected = Base64.getUrlEncoder().withoutPadding().encodeToString(digest)
        return MessageDigest.isEqual(expected.toByteArray(Charsets.US_ASCII), challenge.toByteArray(Charsets.US_ASCII))
    }
}
