package io.projectmagnest.core.common.net

import java.net.InetAddress

/**
 * A literal IPv4 or IPv6 address, as the servlet container reports the peer. Never resolves host names.
 */
class NetworkAddress private constructor(
    val bytes: ByteArray,
) {
    val isIpv6: Boolean get() = bytes.size == IPV6_BYTES

    /**
     * The key under which failed attempts are counted: the address itself for IPv4, its /64 network for IPv6,
     * because one IPv6 connection usually owns a whole /64 (PRD signing-in, technical notes).
     */
    fun attemptKey(): String =
        if (isIpv6) {
            val prefix = bytes.copyOf(IPV6_ATTEMPT_PREFIX_BYTES) + ByteArray(IPV6_BYTES - IPV6_ATTEMPT_PREFIX_BYTES)
            InetAddress.getByAddress(prefix).hostAddress + "/64"
        } else {
            InetAddress.getByAddress(bytes).hostAddress
        }

    override fun equals(other: Any?): Boolean = other is NetworkAddress && bytes.contentEquals(other.bytes)

    override fun hashCode(): Int = bytes.contentHashCode()

    override fun toString(): String = InetAddress.getByAddress(bytes).hostAddress

    companion object {
        private const val IPV6_BYTES = 16
        private const val IPV6_ATTEMPT_PREFIX_BYTES = 8
        private val IPV4_LITERAL = Regex("""^\d{1,3}(\.\d{1,3}){3}$""")
        private val IPV6_LITERAL = Regex("""^[0-9a-fA-F:.]*:[0-9a-fA-F:.]*$""")

        /** Parses a literal address (IPv6 may be in brackets or carry a zone); `null` if it is not one. */
        fun parse(text: String): NetworkAddress? {
            val literal =
                text
                    .trim()
                    .removePrefix("[")
                    .removeSuffix("]")
                    .substringBefore('%')
            // Only literals reach InetAddress, so it never asks DNS.
            val address =
                literal
                    .takeIf { IPV4_LITERAL.matches(it) || IPV6_LITERAL.matches(it) }
                    ?.let { runCatching { InetAddress.getByName(it) }.getOrNull() }
            // IPv4-mapped IPv6 addresses (::ffff:1.2.3.4) are returned as IPv4 by InetAddress already.
            return address?.let { NetworkAddress(it.address) }
        }
    }
}

/** An address range in CIDR notation (`10.0.0.0/8`, `fd00::/8`) or a single address. */
class AddressRange private constructor(
    private val network: ByteArray,
    private val prefixLength: Int,
) {
    fun contains(address: NetworkAddress): Boolean {
        val candidate = address.bytes
        if (candidate.size != network.size) return false
        val fullBytes = prefixLength / BITS_PER_BYTE
        val remainingBits = prefixLength % BITS_PER_BYTE
        val fullBytesMatch = (0 until fullBytes).all { candidate[it] == network[it] }
        val mask = (BYTE_MASK shl (BITS_PER_BYTE - remainingBits)) and BYTE_MASK
        return fullBytesMatch &&
            (remainingBits == 0 || (candidate[fullBytes].toInt() and mask) == (network[fullBytes].toInt() and mask))
    }

    companion object {
        private const val BITS_PER_BYTE = 8
        private const val BYTE_MASK = 0xFF

        /** Parses `address` or `address/prefix`; throws [IllegalArgumentException] with a clear message. */
        fun parse(text: String): AddressRange {
            val parts = text.trim().split('/')
            require(parts.size in 1..2) { "'$text' is not an address or CIDR range" }
            val address = requireNotNull(NetworkAddress.parse(parts[0])) { "'$text' is not an address or CIDR range" }
            val maxPrefix = address.bytes.size * BITS_PER_BYTE
            val prefix =
                if (parts.size == 2) {
                    requireNotNull(parts[1].toIntOrNull()?.takeIf { it in 0..maxPrefix }) {
                        "'$text' has an invalid prefix length"
                    }
                } else {
                    maxPrefix
                }
            return AddressRange(address.bytes, prefix)
        }
    }
}
