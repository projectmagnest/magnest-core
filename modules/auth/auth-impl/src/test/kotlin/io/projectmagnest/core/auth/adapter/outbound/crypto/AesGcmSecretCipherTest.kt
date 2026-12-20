package io.projectmagnest.core.auth.adapter.outbound.crypto

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.projectmagnest.core.auth.api.ServerKeys
import io.projectmagnest.core.auth.domain.UnreadableSecretException
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import java.security.MessageDigest

class AesGcmSecretCipherTest {
    private val plain = "twenty bytes secret!".toByteArray()

    @Test
    @Tag("CORE-AUTH-4")
    fun `decrypts what it encrypted`() {
        val cipher = cipherWith("server-a")

        cipher.decrypt(cipher.encrypt(plain)) shouldBe plain
    }

    @Test
    @Tag("CORE-AUTH-5")
    fun `a value stored under another server key is unreadable`() {
        val stored = cipherWith("server-a").encrypt(plain)

        shouldThrow<UnreadableSecretException> { cipherWith("server-b").decrypt(stored) }
    }

    @Test
    @Tag("CORE-AUTH-5")
    fun `a changed or cut value is unreadable`() {
        val cipher = cipherWith("server-a")
        val stored = cipher.encrypt(plain)
        val changed = stored.copyOf().also { it[it.size - 1] = (it[it.size - 1] + 1).toByte() }

        shouldThrow<UnreadableSecretException> { cipher.decrypt(changed) }
        shouldThrow<UnreadableSecretException> { cipher.decrypt(stored.copyOf(20)) }
        shouldThrow<UnreadableSecretException> { cipher.decrypt(ByteArray(0)) }
    }

    private fun cipherWith(serverKey: String) =
        AesGcmSecretCipher(
            object : ServerKeys {
                override fun derive(purpose: String): ByteArray =
                    MessageDigest.getInstance("SHA-256").digest("$serverKey:$purpose".toByteArray())
            },
        )
}
