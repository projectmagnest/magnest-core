package io.projectmagnest.core.auth.application.port

/** Encrypts values that must be stored but never readable from a leaked database, such as TOTP secrets. */
interface SecretCipher {
    fun encrypt(plain: ByteArray): ByteArray

    fun decrypt(encrypted: ByteArray): ByteArray
}
