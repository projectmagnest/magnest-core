package io.projectmagnest.core.auth.domain

import java.net.URLEncoder
import java.security.SecureRandom

/**
 * The shared secret of an authenticator app: 160 random bits (RFC 4226's recommendation). Shown once as Base32 and as
 * an `otpauth://` URI for the QR code; stored only encrypted.
 */
class TotpSecret(
    val bytes: ByteArray,
) {
    /** RFC 4648 Base32 without padding, as authenticator apps expect. */
    fun base32(): String {
        val out = StringBuilder()
        var buffer = 0
        var bits = 0
        for (byte in bytes) {
            buffer = (buffer shl BYTE_BITS) or (byte.toInt() and BYTE_MASK)
            bits += BYTE_BITS
            while (bits >= BASE32_BITS) {
                out.append(BASE32[(buffer shr (bits - BASE32_BITS)) and BASE32_MASK])
                bits -= BASE32_BITS
            }
        }
        if (bits > 0) out.append(BASE32[(buffer shl (BASE32_BITS - bits)) and BASE32_MASK])
        return out.toString()
    }

    /** What the QR code holds (Key Uri Format): issuer "Magnest", account = the username. */
    fun otpauthUri(account: String): String {
        val label = encode("$ISSUER:$account")
        return "otpauth://totp/$label?secret=${base32()}&issuer=${encode(ISSUER)}&algorithm=SHA1" +
            "&digits=${Totp.DIGITS}&period=${Totp.STEP_SECONDS}"
    }

    override fun toString(): String = "TotpSecret(***)"

    companion object {
        const val SIZE_BYTES = 20
        const val ISSUER = "Magnest"
        private const val BASE32 = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"
        private const val BYTE_BITS = 8
        private const val BYTE_MASK = 0xff
        private const val BASE32_BITS = 5
        private const val BASE32_MASK = 0x1f
        private val random = SecureRandom()

        fun generate(): TotpSecret = TotpSecret(ByteArray(SIZE_BYTES).also(random::nextBytes))

        private fun encode(text: String): String = URLEncoder.encode(text, Charsets.UTF_8).replace("+", "%20")
    }
}
