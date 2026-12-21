package io.projectmagnest.core.setup.application.usecase

import io.projectmagnest.core.common.net.NetworkAddress
import io.projectmagnest.core.setup.application.port.RequestRateLimit
import io.projectmagnest.core.setup.domain.IdentityProof
import io.projectmagnest.core.setup.domain.ServerIdentityKeyPair
import io.projectmagnest.core.setup.domain.TooManyIdentityProofsException

/**
 * Signs an app's random value with the identity key (EXT-CONN-4), so the app knows it talks to the server it pinned
 * before it sends its token or an image. Stores nothing. Limited per network address, so the server is no signing
 * service at volume; the message is fixed by [IdentityProof], so the key signs nothing else.
 */
class ProveServerIdentityUseCase(
    private val identity: ServerIdentityKeyPair,
    private val rateLimit: RequestRateLimit,
) {
    fun execute(
        nonce: String,
        clientAddress: String,
    ): IdentityProofResult {
        val message = IdentityProof.message(nonce)
        val address = NetworkAddress.parse(clientAddress)?.attemptKey() ?: clientAddress
        rateLimit.acquire(address)?.let { throw TooManyIdentityProofsException(it) }
        return IdentityProofResult(identity.publicKey(), identity.sign(message))
    }
}

class IdentityProofResult(
    val publicKey: ByteArray,
    val signature: ByteArray,
)
