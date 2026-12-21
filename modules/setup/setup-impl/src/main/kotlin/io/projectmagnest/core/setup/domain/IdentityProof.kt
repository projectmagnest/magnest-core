package io.projectmagnest.core.setup.domain

import java.util.Base64

/**
 * The message the server signs to prove its identity (EXT-CONN-4): a fixed prefix, so the key signs nothing that could
 * mean anything else, and the app's random value exactly as sent.
 */
object IdentityProof {
    const val PREFIX = "magnest-identity-v1\n"
    private const val MIN_NONCE_BYTES = 16
    private const val MAX_NONCE_BYTES = 64
    private val BASE64URL = Regex("^[A-Za-z0-9_-]+$")

    /** The bytes to sign for [nonce]; throws [NonceInvalidException] for anything but 16 to 64 bytes in base64url. */
    fun message(nonce: String): ByteArray {
        val bytes =
            nonce
                .takeIf(BASE64URL::matches)
                ?.let { runCatching { Base64.getUrlDecoder().decode(it) }.getOrNull() }
        if (bytes == null || bytes.size !in MIN_NONCE_BYTES..MAX_NONCE_BYTES) throw NonceInvalidException()
        return (PREFIX + nonce).toByteArray(Charsets.UTF_8)
    }
}
