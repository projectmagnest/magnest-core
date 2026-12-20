package io.projectmagnest.core.users.domain

import io.projectmagnest.core.common.error.NotFoundException
import io.projectmagnest.core.users.api.UserId
import java.security.MessageDigest
import java.security.SecureRandom
import java.time.Duration
import java.time.Instant
import java.util.Base64
import java.util.UUID

/**
 * The secret part of a one-time link: 32 random bytes, Base64url without padding (43 characters). Only its SHA-256
 * is stored; the token itself exists only in the link.
 */
@JvmInline
value class LinkToken private constructor(
    val value: String,
) {
    fun hash(): ByteArray = MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.US_ASCII))

    /** The first characters, kept so admins can tell links apart; far too few to guess the rest. */
    fun start(): String = value.take(START_LENGTH)

    override fun toString(): String = "LinkToken(${start()}…)"

    companion object {
        private const val SIZE_BYTES = 32
        private const val LENGTH = 43
        private const val START_LENGTH = 6
        private val random = SecureRandom()
        private val format = Regex("[A-Za-z0-9_-]{$LENGTH}")

        fun generate(): LinkToken {
            val bytes = ByteArray(SIZE_BYTES).also(random::nextBytes)
            return LinkToken(Base64.getUrlEncoder().withoutPadding().encodeToString(bytes))
        }

        /** The token if [raw] has the right form; `null` otherwise, without a database lookup. */
        fun parse(raw: String?): LinkToken? = raw?.trim()?.takeIf(format::matches)?.let(::LinkToken)
    }
}

/** A one-time link as stored (PRD data model `one_time_link`). Only reset links exist so far. */
data class OneTimeLink(
    val id: UUID,
    val tokenHash: ByteArray,
    val tokenStart: String,
    val userId: UserId,
    val createdBy: UserId?,
    val createdAt: Instant,
    val expiresAt: Instant,
) {
    companion object {
        /** CORE-AUTH-10: a reset link expires after 24 hours. */
        val RESET_LIFETIME: Duration = Duration.ofHours(24)

        fun reset(
            token: LinkToken,
            userId: UserId,
            createdBy: UserId?,
            now: Instant,
        ) = OneTimeLink(UUID.randomUUID(), token.hash(), token.start(), userId, createdBy, now, now + RESET_LIFETIME)
    }

    override fun equals(other: Any?): Boolean = other is OneTimeLink && other.id == id

    override fun hashCode(): Int = id.hashCode()
}

/** Unknown, used, replaced by a newer link, expired, or for a user who is no longer active: all look the same. */
class ResetLinkInvalidException : NotFoundException("users.link-invalid", "This reset link does not work (any more).")
