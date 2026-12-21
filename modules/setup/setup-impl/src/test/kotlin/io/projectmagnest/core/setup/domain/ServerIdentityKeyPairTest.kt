package io.projectmagnest.core.setup.domain

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.projectmagnest.core.setup.application.usecase.ProveServerIdentityUseCase
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import java.security.KeyFactory
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.time.Duration
import java.util.Base64

@Tag("EXT-CONN-4")
class ServerIdentityKeyPairTest {
    private val identity = ServerIdentityKeyPair.generate()

    @Test
    fun `the key file holds the pair, and reading it gives the same identity`() {
        val read = ServerIdentityKeyPair.decode(identity.encoded())
        read.publicKey().contentEquals(identity.publicKey()) shouldBe true
        identity.publicKey().size shouldBe 32
    }

    @Test
    fun `a damaged key file or one with halves of two pairs is refused`() {
        shouldThrow<InvalidServerIdentityException> { ServerIdentityKeyPair.decode("not a key") }
        val mixed =
            identity.encoded().lines()[0] + "\n" + ServerIdentityKeyPair.generate().encoded().lines()[1]
        shouldThrow<InvalidServerIdentityException> { ServerIdentityKeyPair.decode(mixed) }
    }

    @Test
    fun `the proof verifies with the public key apps pinned, and covers exactly the nonce sent`() {
        // given
        val nonce = Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(32) { it.toByte() })

        // when
        val proof = ProveServerIdentityUseCase(identity) { null }.execute(nonce, "192.0.2.1")

        // then
        verifies(proof.publicKey, "magnest-identity-v1\n$nonce", proof.signature) shouldBe true
        verifies(proof.publicKey, nonce, proof.signature) shouldBe false
    }

    @Test
    fun `a nonce that is not 16 to 64 bytes of base64url is refused`() {
        val prove = ProveServerIdentityUseCase(identity) { null }
        listOf("", "short", "a".repeat(200), "has spaces and = padding=").forEach {
            shouldThrow<NonceInvalidException> { prove.execute(it, "192.0.2.1") }
        }
    }

    @Test
    fun `too many proofs from one address are refused`() {
        val prove = ProveServerIdentityUseCase(identity) { Duration.ofSeconds(20) }
        shouldThrow<TooManyIdentityProofsException> { prove.execute("A".repeat(22), "192.0.2.1") }
    }

    private fun verifies(
        rawPublicKey: ByteArray,
        message: String,
        signature: ByteArray,
    ): Boolean {
        val x509 = Base64.getDecoder().decode("MCowBQYDK2VwAyEA") + rawPublicKey
        return Signature.getInstance("Ed25519").run {
            initVerify(KeyFactory.getInstance("Ed25519").generatePublic(X509EncodedKeySpec(x509)))
            update(message.toByteArray())
            verify(signature)
        }
    }
}
