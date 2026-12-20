package io.projectmagnest.core.setup.domain

import io.projectmagnest.core.common.crypto.Hkdf
import java.security.SecureRandom
import java.util.Base64

/**
 * The server's own secret key (CORE-START-1): 256 random bits, created on the first start and kept outside the
 * database, in the data folder, which is part of the system backup. It will encrypt sensitive values in the
 * database, such as second factor secrets. Nobody chooses or enters it.
 */
class ServerSecretKey private constructor(
    private val bytes: ByteArray,
) {
    fun bytes(): ByteArray = bytes.copyOf()

    /**
     * A 32-byte key for one [purpose], derived with HKDF-SHA256 (RFC 5869; the secret key is the input key material,
     * the purpose the info). Different purposes give unrelated keys; the secret key itself is never used directly.
     */
    fun derive(purpose: String): ByteArray {
        require(purpose.isNotBlank()) { "A derived key needs a purpose" }
        return Hkdf.sha256(bytes, SALT, purpose.toByteArray(Charsets.UTF_8), SIZE_BYTES)
    }

    /** The text stored in the key file. */
    fun encoded(): String = Base64.getEncoder().encodeToString(bytes)

    override fun equals(other: Any?): Boolean = other is ServerSecretKey && bytes.contentEquals(other.bytes)

    override fun hashCode(): Int = bytes.contentHashCode()

    override fun toString(): String = "ServerSecretKey(***)"

    companion object {
        const val SIZE_BYTES = 32
        private val SALT = "magnest-server-key".toByteArray(Charsets.UTF_8)
        private val random = SecureRandom()

        fun generate(): ServerSecretKey = ServerSecretKey(ByteArray(SIZE_BYTES).also(random::nextBytes))

        /** Reads the key file's text; throws [InvalidSecretKeyException] if it is not a key. */
        fun decode(text: String): ServerSecretKey {
            val bytes =
                runCatching { Base64.getDecoder().decode(text.trim()) }
                    .getOrNull()
                    ?.takeIf { it.size == SIZE_BYTES }
                    ?: throw InvalidSecretKeyException("The secret key file does not contain a valid key.")
            return ServerSecretKey(bytes)
        }
    }
}

/**
 * The key file exists but cannot be read or is damaged. The server must not start: creating a new key would make
 * everything encrypted with the old one unreadable.
 */
class InvalidSecretKeyException(
    message: String,
    cause: Throwable? = null,
) : IllegalStateException(message, cause)
