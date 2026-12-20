package io.projectmagnest.core.common.crypto

import javax.crypto.KDF
import javax.crypto.spec.HKDFParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Key derivation (HKDF-SHA256, RFC 5869) with the JDK's `KDF` API, for domain code that rule A2 keeps away from
 * `javax.crypto`. Example: setup's `ServerSecretKey.derive`, one key per purpose from the server's secret key.
 */
object Hkdf {
    fun sha256(
        inputKey: ByteArray,
        salt: ByteArray,
        info: ByteArray,
        length: Int,
    ): ByteArray {
        val parameters =
            HKDFParameterSpec
                .ofExtract()
                .addIKM(SecretKeySpec(inputKey, "HKDF"))
                .addSalt(salt)
                .thenExpand(info, length)
        return KDF.getInstance("HKDF-SHA256").deriveData(parameters)
    }
}
