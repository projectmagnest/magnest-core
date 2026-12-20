package io.projectmagnest.core.auth.domain

import java.security.MessageDigest
import java.security.SecureRandom

/**
 * A single-use code for a lost phone (CORE-AUTH-6), shown like `hvue-n8ws` (PRD mockup): 8 characters from 31 letters
 * and digits that cannot be mistaken for each other (no 0/o, 1/l/i). About 40 bits; it is asked for only after the
 * right password and wrong codes are slowed down. Only its SHA-256 is stored.
 */
class RecoveryCode private constructor(
    /** Without the dash, lower case. */
    private val normalized: String,
) {
    /** As shown to the user: two groups of four. */
    val display: String get() = "${normalized.take(GROUP)}-${normalized.drop(GROUP)}"

    fun hash(): TokenHash =
        TokenHash(MessageDigest.getInstance("SHA-256").digest(normalized.toByteArray(Charsets.US_ASCII)))

    override fun toString(): String = "RecoveryCode(***)"

    companion object {
        const val COUNT = 10
        private const val LENGTH = 8
        private const val GROUP = 4
        private const val ALPHABET = "abcdefghjkmnpqrstuvwxyz23456789"
        private val random = SecureRandom()

        fun generate(): RecoveryCode =
            RecoveryCode(String(CharArray(LENGTH) { ALPHABET[random.nextInt(ALPHABET.length)] }))

        fun generateSet(): List<RecoveryCode> = List(COUNT) { generate() }

        /** What a person typed: case, spaces and dashes do not matter. `null` if it cannot be a recovery code. */
        fun parse(typed: String): RecoveryCode? {
            val normalized = typed.lowercase().filterNot { it.isWhitespace() || it == '-' }
            return normalized.takeIf { it.length == LENGTH && it.all(ALPHABET::contains) }?.let(::RecoveryCode)
        }
    }
}
