package io.projectmagnest.core.auth.api

/**
 * The server's identity, an Ed25519 key pair that lets apps and extensions recognize it at any address
 * (EXT-CONN-4). Auth hands the public key to an app together with its token, so the app pins the key of the server
 * it signed in to.
 *
 * Provided by the setup context, which creates and keeps the key. It lives here, not in `setup-api`, for the same
 * reason as [HttpsRequirement]: setup depends on auth, so auth must not depend on setup (rule A12).
 */
interface ServerIdentity {
    /** The raw 32-byte Ed25519 public key. */
    fun publicKey(): ByteArray

    /** Signs [message] with the private key; 64 bytes. */
    fun sign(message: ByteArray): ByteArray
}
