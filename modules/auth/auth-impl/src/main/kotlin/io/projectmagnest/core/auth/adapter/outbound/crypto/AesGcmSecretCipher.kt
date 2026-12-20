package io.projectmagnest.core.auth.adapter.outbound.crypto

import io.projectmagnest.core.auth.api.ServerKeys
import io.projectmagnest.core.auth.application.port.SecretCipher
import io.projectmagnest.core.auth.domain.UnreadableSecretException
import org.springframework.stereotype.Component
import java.security.GeneralSecurityException
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * AES-256-GCM with a key derived from the server's secret key for this one purpose. Stored form: 12-byte random nonce
 * followed by the ciphertext and its tag. Without the secret key file, a copy of the database does not reveal the
 * second factor secrets; GCM also notices if a stored value was changed. A value stored under another secret key or
 * changed in the database fails the tag check: [decrypt] then throws [UnreadableSecretException].
 */
@Component
class AesGcmSecretCipher(
    serverKeys: ServerKeys,
) : SecretCipher {
    private val key = SecretKeySpec(serverKeys.derive(PURPOSE), "AES")
    private val random = SecureRandom()

    override fun encrypt(plain: ByteArray): ByteArray {
        val nonce = ByteArray(NONCE_BYTES).also(random::nextBytes)
        val cipher =
            Cipher.getInstance(TRANSFORMATION).apply {
                init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(TAG_BITS, nonce))
            }
        return nonce + cipher.doFinal(plain)
    }

    override fun decrypt(encrypted: ByteArray): ByteArray {
        if (encrypted.size < NONCE_BYTES + TAG_BITS / Byte.SIZE_BITS) {
            throw UnreadableSecretException("The stored value is too short to be encrypted with $TRANSFORMATION.")
        }
        val nonce = encrypted.copyOfRange(0, NONCE_BYTES)
        return try {
            Cipher
                .getInstance(TRANSFORMATION)
                .apply { init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, nonce)) }
                .doFinal(encrypted, NONCE_BYTES, encrypted.size - NONCE_BYTES)
        } catch (e: GeneralSecurityException) {
            // AEADBadTagException in practice: another key, or a changed value.
            throw UnreadableSecretException("The stored value cannot be decrypted with the current key.", e)
        }
    }

    private companion object {
        const val PURPOSE = "auth.totp-secret"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val NONCE_BYTES = 12
        const val TAG_BITS = 128
    }
}
