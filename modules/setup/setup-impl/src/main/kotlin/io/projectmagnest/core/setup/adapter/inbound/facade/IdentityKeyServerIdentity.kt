package io.projectmagnest.core.setup.adapter.inbound.facade

import io.projectmagnest.core.auth.api.ServerIdentity
import io.projectmagnest.core.setup.domain.ServerIdentityKeyPair
import org.springframework.stereotype.Component

/** Gives the auth context the server's identity (EXT-CONN-4): its public key for apps that connect. */
@Component
class IdentityKeyServerIdentity(
    private val identity: ServerIdentityKeyPair,
) : ServerIdentity {
    override fun publicKey(): ByteArray = identity.publicKey()

    override fun sign(message: ByteArray): ByteArray = identity.sign(message)
}
