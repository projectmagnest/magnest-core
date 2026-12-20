package io.projectmagnest.core.auth.application.port

import io.projectmagnest.core.auth.domain.UnreadableSecretException

/** Encrypts values that must be stored but never readable from a leaked database, such as TOTP secrets. */
interface SecretCipher {
    fun encrypt(plain: ByteArray): ByteArray

    /**
     * Throws [UnreadableSecretException] if [encrypted] was not made by [encrypt] with the current key: it was
     * stored under another server secret key, or changed in the database.
     */
    fun decrypt(encrypted: ByteArray): ByteArray
}
