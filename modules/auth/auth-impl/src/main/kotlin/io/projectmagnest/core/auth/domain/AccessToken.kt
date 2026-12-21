package io.projectmagnest.core.auth.domain

import io.projectmagnest.core.auth.api.AppScope
import java.security.MessageDigest
import java.security.SecureRandom
import java.time.Duration
import java.time.Instant
import java.util.Base64
import java.util.UUID

/** One connected app or extension (CORE-AUTH-7). Shown in Settings › Devices (CORE-AUTH-8). */
data class AccessToken(
    val id: UUID,
    /** Id of the user in the users context. */
    val userId: UUID,
    val client: AppClient,
    val platform: String,
    val scopes: Set<AppScope>,
    val tokenHash: TokenHash,
    val createdAt: Instant,
    val lastUsedAt: Instant,
) {
    val appName: String get() = client.nameOn(platform) ?: client.id

    /** An app stays connected until it has not been used for 90 days (longer than a browser's 30). */
    fun isExpired(now: Instant): Boolean = !now.isBefore(lastUsedAt.plus(IDLE_TIMEOUT))

    /** Use is recorded at most once a minute, so that every request does not write to the database. */
    fun shouldRecordUse(now: Instant): Boolean = !now.isBefore(lastUsedAt.plus(RECORD_USE_INTERVAL))

    companion object {
        val IDLE_TIMEOUT: Duration = Duration.ofDays(90)
        val RECORD_USE_INTERVAL: Duration = Duration.ofMinutes(1)
    }
}

/**
 * The secret an app sends as `Authorization: Bearer`: `mgn_` and 256 random bits, base64url. The prefix lets secret
 * scanners and people recognize it. Only its [hash] is stored; it is shown to the app once.
 */
class AppTokenSecret private constructor(
    val value: String,
) {
    fun hash(): TokenHash = TokenHash(sha256(value))

    override fun toString(): String = "AppTokenSecret(***)"

    companion object {
        const val PREFIX = "mgn_"
        private val FORMAT = Regex("^mgn_[A-Za-z0-9_-]{43}$")

        fun generate(): AppTokenSecret = AppTokenSecret(PREFIX + RandomSecret.generate())

        /** A token from a request, or `null` if it cannot be one. */
        fun parse(raw: String?): AppTokenSecret? = raw?.takeIf(FORMAT::matches)?.let(::AppTokenSecret)
    }
}

/** The one-time code of the connect flow: 256 random bits, base64url. Only its [hash] is stored. */
class AuthorizationCodeSecret private constructor(
    val value: String,
) {
    fun hash(): TokenHash = TokenHash(sha256(value))

    override fun toString(): String = "AuthorizationCodeSecret(***)"

    companion object {
        private val FORMAT = Regex("^[A-Za-z0-9_-]{43}$")

        fun generate(): AuthorizationCodeSecret = AuthorizationCodeSecret(RandomSecret.generate())

        fun parse(raw: String?): AuthorizationCodeSecret? = raw?.takeIf(FORMAT::matches)?.let(::AuthorizationCodeSecret)
    }
}

/** A stored one-time code (CORE-AUTH-7): it works once, within 60 seconds, for the client that asked for it. */
data class AuthorizationCode(
    val codeHash: TokenHash,
    val userId: UUID,
    val client: AppClient,
    val platform: String,
    val redirectUri: String,
    val codeChallenge: String,
    val scopes: Set<AppScope>,
    val expiresAt: Instant,
    val usedAt: Instant?,
    /** The token the code gave, once used. */
    val accessTokenId: UUID?,
) {
    fun isExpired(now: Instant): Boolean = !now.isBefore(expiresAt)

    companion object {
        val LIFETIME: Duration = Duration.ofSeconds(60)
    }
}

private object RandomSecret {
    private const val RANDOM_BYTES = 32
    private val random = SecureRandom()
    private val encoder = Base64.getUrlEncoder().withoutPadding()

    fun generate(): String = encoder.encodeToString(ByteArray(RANDOM_BYTES).also(random::nextBytes))
}

private fun sha256(value: String): ByteArray =
    MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.US_ASCII))
