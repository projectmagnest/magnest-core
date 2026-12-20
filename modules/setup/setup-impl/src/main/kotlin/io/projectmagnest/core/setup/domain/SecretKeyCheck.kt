package io.projectmagnest.core.setup.domain

import java.security.MessageDigest

/**
 * A value derived from the server's secret key ([ServerSecretKey.check]) and kept in the database. It reveals nothing
 * about the key, but tells whether a key file belongs to this database (CORE-START-1). Compared in constant time.
 */
class SecretKeyCheck(
    bytes: ByteArray,
) {
    private val bytes = bytes.copyOf()

    fun bytes(): ByteArray = bytes.copyOf()

    override fun equals(other: Any?): Boolean = other is SecretKeyCheck && MessageDigest.isEqual(bytes, other.bytes)

    override fun hashCode(): Int = bytes.contentHashCode()

    override fun toString(): String = "SecretKeyCheck(***)"
}
