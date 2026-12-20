package io.projectmagnest.core.auth.adapter.outbound.crypto

import io.projectmagnest.core.auth.api.ServerKeys
import io.projectmagnest.core.auth.application.port.SecretCipher
import org.springframework.stereotype.Component
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * AES-256-GCM with a key derived from the server's secret key for this one purpose. Stored form: 12-byte random nonce
 * followed by the ciphertext and its tag. Without the secret key file, a copy of the database does not reveal the
 * second factor secrets; GCM also notices if a stored value was changed.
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
        val nonce = encrypted.copyOfRange(0, NONCE_BYTES)
        val cipher =
            Cipher.getInstance(TRANSFORMATION).apply {
                init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, nonce))
            }
        return cipher.doFinal(encrypted, NONCE_BYTES, encrypted.size - NONCE_BYTES)
    }

    private companion object {
        const val PURPOSE = "auth.totp-secret"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val NONCE_BYTES = 12
        const val TAG_BITS = 128
    }
}
