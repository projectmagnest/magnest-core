package io.projectmagnest.core.auth.domain

import io.projectmagnest.core.common.crypto.Hmac
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.time.Instant

/**
 * Time-based one-time codes (TOTP, RFC 6238) as authenticator apps make them: HMAC-SHA1, 6 digits, a new code every
 * 30 seconds. Implemented here because it is small and fully covered by the RFC's test values; no library needed.
 */
object Totp {
    const val DIGITS = 6
    const val STEP_SECONDS = 30L

    /** Clocks of phones drift: the code before and after the current one are accepted too. */
    const val TOLERANCE_STEPS = 1

    private const val MODULO = 1_000_000
    private const val LOW_NIBBLE = 0x0f
    private const val NO_SIGN_BIT = 0x7fffffff

    fun stepAt(time: Instant): Long = Math.floorDiv(time.epochSecond, STEP_SECONDS)

    /** The code for [step], with leading zeros. */
    fun code(
        secret: ByteArray,
        step: Long,
    ): String {
        val hash = Hmac.sha1(secret, ByteBuffer.allocate(Long.SIZE_BYTES).putLong(step).array())
        val offset = hash.last().toInt() and LOW_NIBBLE
        val binary = ByteBuffer.wrap(hash, offset, Int.SIZE_BYTES).int and NO_SIGN_BIT
        return (binary % MODULO).toString().padStart(DIGITS, '0')
    }

    /**
     * The step whose code [typed] is, within the tolerance around [now]; `null` if none. Steps up to [lastUsedStep]
     * are refused, so each code works only once (CORE-AUTH-5). Spaces in [typed] are ignored.
     */
    fun matchingStep(
        secret: ByteArray,
        typed: String,
        now: Instant,
        lastUsedStep: Long?,
    ): Long? {
        val code = typed.filterNot { it.isWhitespace() }
        if (code.length != DIGITS || !code.all { it.isDigit() }) return null
        val current = stepAt(now)
        return (current - TOLERANCE_STEPS..current + TOLERANCE_STEPS)
            .filter { lastUsedStep == null || it > lastUsedStep }
            .firstOrNull { step -> MessageDigest.isEqual(code(secret, step).toByteArray(), code.toByteArray()) }
    }
}
