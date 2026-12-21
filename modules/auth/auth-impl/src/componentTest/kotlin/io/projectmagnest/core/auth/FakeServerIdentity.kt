package io.projectmagnest.core.auth

import io.projectmagnest.core.auth.api.ServerIdentity
import org.springframework.stereotype.Component
import java.security.KeyPairGenerator
import java.security.Signature

/** The setup context, which owns the identity key file, is not on the classpath; a key pair made for the test run. */
@Component
class FakeServerIdentity : ServerIdentity {
    private val pair = KeyPairGenerator.getInstance("Ed25519").generateKeyPair()

    override fun publicKey(): ByteArray =
        pair.public.encoded
            .takeLast(PUBLIC_KEY_BYTES)
            .toByteArray()

    override fun sign(message: ByteArray): ByteArray =
        Signature.getInstance("Ed25519").run {
            initSign(pair.private)
            update(message)
            sign()
        }

    private companion object {
        const val PUBLIC_KEY_BYTES = 32
    }
}
