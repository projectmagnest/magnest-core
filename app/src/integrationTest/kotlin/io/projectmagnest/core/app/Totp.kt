package io.projectmagnest.core.app

import java.nio.ByteBuffer
import java.time.Instant
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

private const val BASE32_BITS = 5
private const val STEP_SECONDS = 30
private const val LOW_NIBBLE = 0x0f
private const val NO_SIGN_BIT = 0x7fffffff
private const val MODULO = 1_000_000
private const val DIGITS = 6

/**
 * What an authenticator app shows [offset] 30-second steps from now (RFC 6238); each step's code works once. Computed
 * here because the auth context's classes are not on the integration tests' compile classpath.
 */
fun totpCode(
    base32: String,
    offset: Long,
): String {
    val step = Instant.now().epochSecond / STEP_SECONDS + offset
    val mac = Mac.getInstance("HmacSHA1").apply { init(SecretKeySpec(decodeBase32(base32), "HmacSHA1")) }
    val hash = mac.doFinal(ByteBuffer.allocate(Long.SIZE_BYTES).putLong(step).array())
    val offsetInHash = hash.last().toInt() and LOW_NIBBLE
    val binary = ByteBuffer.wrap(hash, offsetInHash, Int.SIZE_BYTES).int and NO_SIGN_BIT
    return (binary % MODULO).toString().padStart(DIGITS, '0')
}

private fun decodeBase32(text: String): ByteArray {
    val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"
    var buffer = 0
    var bits = 0
    val out = mutableListOf<Byte>()
    for (char in text) {
        buffer = (buffer shl BASE32_BITS) or alphabet.indexOf(char)
        bits += BASE32_BITS
        if (bits >= Byte.SIZE_BITS) {
            out += (buffer shr (bits - Byte.SIZE_BITS)).toByte()
            bits -= Byte.SIZE_BITS
        }
    }
    return out.toByteArray()
}
