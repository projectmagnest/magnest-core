package io.projectmagnest.core.auth.application.usecase

import io.projectmagnest.core.auth.application.port.FailedSignInStore
import io.projectmagnest.core.auth.application.port.PasswordChecker
import io.projectmagnest.core.auth.application.port.PendingSignInRepository
import io.projectmagnest.core.auth.application.port.RecoveryCodeRepository
import io.projectmagnest.core.auth.application.port.SecondFactorRepository
import io.projectmagnest.core.auth.application.port.SecretCipher
import io.projectmagnest.core.auth.application.port.WebSessionRepository
import io.projectmagnest.core.auth.domain.LoginKey
import io.projectmagnest.core.auth.domain.PendingSignIn
import io.projectmagnest.core.auth.domain.SecondFactor
import io.projectmagnest.core.auth.domain.TokenHash
import io.projectmagnest.core.auth.domain.UnreadableSecretException
import io.projectmagnest.core.auth.domain.WebSession
import io.projectmagnest.core.common.throttle.FailedAttempts
import io.projectmagnest.core.users.api.UserSummary
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.UUID

class MutableClock(
    var now: Instant,
) : Clock() {
    override fun getZone(): ZoneId = ZoneOffset.UTC

    override fun withZone(zone: ZoneId): Clock = this

    override fun instant(): Instant = now
}

class InMemoryWebSessionRepository : WebSessionRepository {
    val sessions = mutableMapOf<UUID, WebSession>()

    override fun insert(session: WebSession) {
        sessions[session.id] = session
    }

    override fun findByTokenHash(hash: TokenHash): WebSession? = sessions.values.firstOrNull { it.tokenHash == hash }

    override fun recordUse(
        id: UUID,
        at: Instant,
    ) {
        sessions.computeIfPresent(id) { _, session -> session.copy(lastUsedAt = at) }
    }

    override fun delete(id: UUID) {
        sessions.remove(id)
    }

    override fun findByUser(userId: UUID): List<WebSession> =
        sessions.values.filter { it.userId == userId }.sortedByDescending { it.lastUsedAt }

    override fun deleteByUserExcept(
        userId: UUID,
        keep: UUID?,
    ): Int {
        val gone = sessions.values.filter { it.userId == userId && it.id != keep }
        gone.forEach { sessions.remove(it.id) }
        return gone.size
    }

    override fun deleteOfUser(
        id: UUID,
        userId: UUID,
    ): Boolean = sessions[id]?.takeIf { it.userId == userId }?.let { sessions.remove(id) } != null

    override fun deleteUnusedSince(before: Instant): Int {
        val old = sessions.values.filter { it.lastUsedAt.isBefore(before) }
        old.forEach { sessions.remove(it.id) }
        return old.size
    }
}

class InMemoryFailedSignInStore : FailedSignInStore {
    val rows = mutableMapOf<Pair<LoginKey, String>, Pair<FailedAttempts, Instant>>()

    override fun lock(
        key: LoginKey,
        address: String,
        now: Instant,
    ): FailedAttempts = rows[key to address]?.first ?: FailedAttempts.NONE

    override fun save(
        key: LoginKey,
        address: String,
        attempts: FailedAttempts,
        now: Instant,
    ) {
        rows[key to address] = attempts to now
    }

    override fun clearAll(key: LoginKey) {
        rows.keys.removeIf { it.first == key }
    }

    override fun clear(
        key: LoginKey,
        address: String,
    ) {
        rows.remove(key to address)
    }

    override fun deleteIdleSince(before: Instant): Int {
        val old = rows.filterValues { (_, lastFailed) -> lastFailed.isBefore(before) }.keys
        old.forEach(rows::remove)
        return old.size
    }
}

class InMemorySecondFactorRepository : SecondFactorRepository {
    val rows = mutableMapOf<UUID, SecondFactor>()

    override fun find(userId: UUID): SecondFactor? = rows[userId]

    override fun lock(userId: UUID): SecondFactor? = rows[userId]

    override fun save(secondFactor: SecondFactor) {
        rows[secondFactor.userId] = secondFactor
    }

    override fun delete(userId: UUID) {
        rows.remove(userId)
    }

    override fun enabledSince(userIds: Collection<UUID>): Map<UUID, Instant> =
        userIds.mapNotNull { id -> rows[id]?.enabledAt?.let { id to it } }.toMap()
}

class InMemoryRecoveryCodeRepository : RecoveryCodeRepository {
    /** (user, hash) → used at. */
    val codes = mutableMapOf<Pair<UUID, TokenHash>, Instant?>()

    override fun replaceAll(
        userId: UUID,
        hashes: List<TokenHash>,
    ) {
        deleteAll(userId)
        hashes.forEach { codes[userId to it] = null }
    }

    override fun countUnused(userId: UUID): Int = codes.count { (key, used) -> key.first == userId && used == null }

    override fun use(
        userId: UUID,
        hash: TokenHash,
        at: Instant,
    ): Boolean {
        val key = userId to hash
        if (key !in codes || codes[key] != null) return false
        codes[key] = at
        return true
    }

    override fun deleteAll(userId: UUID) {
        codes.keys.removeIf { it.first == userId }
    }
}

class InMemoryPendingSignInRepository : PendingSignInRepository {
    val rows = mutableMapOf<UUID, PendingSignIn>()

    override fun insert(pending: PendingSignIn) {
        rows[pending.id] = pending
    }

    override fun findByTokenHash(hash: TokenHash): PendingSignIn? = rows.values.firstOrNull { it.tokenHash == hash }

    override fun delete(id: UUID) {
        rows.remove(id)
    }

    override fun deleteByUser(userId: UUID) {
        rows.values.removeIf { it.userId == userId }
    }

    override fun deleteExpiredSince(before: Instant): Int {
        val old = rows.values.filter { it.expiresAt.isBefore(before) }
        old.forEach { rows.remove(it.id) }
        return old.size
    }
}

/**
 * Reverses the bytes: enough to prove that the stored form is not the secret and that decrypting is used. With
 * [keyLost], decrypting fails as it does after the server's secret key changed.
 */
class ReversingCipher : SecretCipher {
    var keyLost = false

    override fun encrypt(plain: ByteArray): ByteArray = plain.reversedArray()

    override fun decrypt(encrypted: ByteArray): ByteArray {
        if (keyLost) throw UnreadableSecretException("Stored with another key")
        return encrypted.reversedArray()
    }
}

/** Accounts by lower-case login (username and email both map to the account), with their password. */
class FakePasswordChecker : PasswordChecker {
    val accounts = mutableMapOf<String, Pair<UserSummary, String>>()
    val inactive = mutableSetOf<UUID>()
    var passwordChecks = 0

    fun add(
        user: UserSummary,
        password: String,
        vararg logins: String,
    ) {
        logins.forEach { accounts[it.lowercase()] = user to password }
    }

    override fun findAccountId(login: String): UUID? = accounts[login.trim().lowercase()]?.first?.id?.value

    override fun checkPassword(
        login: String,
        password: String,
    ): UserSummary? {
        passwordChecks++
        val (user, right) = accounts[login.trim().lowercase()] ?: return null
        return user.takeIf { password == right && user.id.value !in inactive }
    }

    override fun verifyPassword(
        userId: UUID,
        password: String,
    ): Boolean {
        passwordChecks++
        return accounts.values.any { (user, right) ->
            user.id.value == userId && right == password &&
                userId !in inactive
        }
    }

    override fun changePassword(
        userId: UUID,
        newPassword: String,
    ) {
        accounts.replaceAll { _, entry -> if (entry.first.id.value == userId) entry.first to newPassword else entry }
    }
}
