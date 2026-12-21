package io.projectmagnest.core.setup.domain

import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.Signature
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import java.util.UUID

/**
 * The server's identity (EXT-CONN-4, PRD installation): an Ed25519 key pair created on the first start, kept in the
 * data folder next to the secret key and backed up with it. Apps and extensions pin the public key when they connect;
 * the server proves it holds the private key by signing a random value they send. Never rotated by itself.
 */
class ServerIdentityKeyPair private constructor(
    private val privateKey: PrivateKey,
    private val publicKeyEncoded: ByteArray,
) {
    /** The raw 32-byte public key (RFC 8032), as apps see it. */
    fun publicKey(): ByteArray =
        publicKeyEncoded.copyOfRange(publicKeyEncoded.size - PUBLIC_KEY_BYTES, publicKeyEncoded.size)

    fun sign(message: ByteArray): ByteArray =
        Signature.getInstance(ALGORITHM).run {
            initSign(privateKey)
            update(message)
            sign()
        }

    /** The text stored in the key file: the private key (PKCS#8) and the public key (X.509), Base64, one per line. */
    fun encoded(): String {
        val encoder = Base64.getEncoder()
        return encoder.encodeToString(privateKey.encoded) + "\n" + encoder.encodeToString(publicKeyEncoded) + "\n"
    }

    override fun toString(): String =
        "ServerIdentityKeyPair(publicKey=${Base64.getEncoder().encodeToString(publicKey())})"

    companion object {
        const val ALGORITHM = "Ed25519"
        const val PUBLIC_KEY_BYTES = 32

        fun generate(): ServerIdentityKeyPair {
            val pair = KeyPairGenerator.getInstance(ALGORITHM).generateKeyPair()
            return ServerIdentityKeyPair(pair.private, pair.public.encoded)
        }

        /** Reads the key file's text; throws [InvalidServerIdentityException] if it is not a key pair that fits. */
        fun decode(text: String): ServerIdentityKeyPair {
            val pair =
                runCatching {
                    val (privatePart, publicPart) =
                        text
                            .trim()
                            .lines()
                            .map(String::trim)
                            .filter(String::isNotEmpty)
                    val decoder = Base64.getDecoder()
                    val factory = KeyFactory.getInstance(ALGORITHM)
                    val private = factory.generatePrivate(PKCS8EncodedKeySpec(decoder.decode(privatePart)))
                    val public = factory.generatePublic(X509EncodedKeySpec(decoder.decode(publicPart)))
                    ServerIdentityKeyPair(private, public.encoded)
                }.getOrNull()
                    ?: throw InvalidServerIdentityException("The identity key file does not contain a key pair.")
            if (!pair.halvesFit()) {
                throw InvalidServerIdentityException(
                    "The identity key file holds two halves that do not fit.",
                )
            }
            return pair
        }
    }

    private fun halvesFit(): Boolean {
        val probe = "magnest-identity-self-check".toByteArray(Charsets.UTF_8)
        return Signature.getInstance(ALGORITHM).run {
            initVerify(KeyFactory.getInstance(ALGORITHM).generatePublic(X509EncodedKeySpec(publicKeyEncoded)))
            update(probe)
            verify(sign(probe))
        }
    }
}

/** The identity key file exists but cannot be read or is damaged. The server must not start. */
open class InvalidServerIdentityException(
    message: String,
    cause: Throwable? = null,
) : IllegalStateException(message, cause)

/** The identity key file is missing, but apps may have pinned the old identity: the server must not start. */
class ServerIdentityMissingException(
    val location: String,
    installationId: UUID,
) : InvalidServerIdentityException(
        "The identity key file $location is missing, but installation $installationId already has an identity.",
    )

/** The identity key file belongs to another installation than this database. */
class ServerIdentityMismatchException(
    val location: String,
    installationId: UUID,
) : InvalidServerIdentityException(
        "The identity key file $location does not belong to installation $installationId in this database.",
    )
