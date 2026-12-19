package io.projectmagnest.core.setup.domain

import java.security.MessageDigest
import java.security.SecureRandom

/**
 * The one-time code that protects the setup page of a public server (CORE-START-4). It exists only in memory and
 * in the server log, so every restart creates a new one and the old one stops working.
 *
 * 12 characters from Crockford's base32 alphabet (about 60 bits), shown as `XXXX-XXXX-XXXX`. When checking, case,
 * dashes and spaces do not matter, and the easily confused letters O, I and L count as 0, 1 and 1.
 */
class SetupCode private constructor(
    private val characters: String,
) {
    /** The form shown in the log, e.g. `7K2D-9QXM-4HBR`. */
    val display: String get() = characters.chunked(GROUP).joinToString("-")

    /** Compares in constant time, so the time taken does not reveal how much of the input was right. */
    fun matches(input: String?): Boolean {
        val normalized = normalize(input ?: return false)
        return MessageDigest.isEqual(characters.toByteArray(), normalized.toByteArray())
    }

    override fun toString(): String = "SetupCode(***)"

    companion object {
        const val ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"
        const val LENGTH = 12
        private const val GROUP = 4
        private val random = SecureRandom()

        fun generate(): SetupCode = SetupCode(String(CharArray(LENGTH) { ALPHABET[random.nextInt(ALPHABET.length)] }))

        /** For tests: a code with known characters. */
        fun of(text: String): SetupCode {
            val normalized = normalize(text)
            require(normalized.length == LENGTH && normalized.all { it in ALPHABET }) { "Not a setup code" }
            return SetupCode(normalized)
        }

        private fun normalize(input: String): String =
            input
                .uppercase()
                .filterNot { it == '-' || it.isWhitespace() }
                .map {
                    when (it) {
                        'O' -> '0'
                        'I', 'L' -> '1'
                        else -> it
                    }
                }.joinToString("")
    }
}
