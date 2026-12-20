package io.projectmagnest.core.common.crypto

import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Keyed hashes (HMAC, RFC 2104) from the JDK, for domain code: rule A2 keeps `javax.crypto` out of `domain`
 * packages, so they call this instead. Example: auth's TOTP codes (RFC 6238) use [sha1].
 */
object Hmac {
    /** HMAC-SHA1. Only for algorithms that require it, such as TOTP; SHA-1 is fine inside HMAC. */
    fun sha1(
        key: ByteArray,
        data: ByteArray,
    ): ByteArray = Mac.getInstance("HmacSHA1").apply { init(SecretKeySpec(key, "HmacSHA1")) }.doFinal(data)
}
