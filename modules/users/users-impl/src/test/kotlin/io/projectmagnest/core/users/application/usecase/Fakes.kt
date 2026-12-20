package io.projectmagnest.core.users.application.usecase

import io.projectmagnest.core.users.api.AccountNotice
import io.projectmagnest.core.users.api.AccountNoticeKind
import io.projectmagnest.core.users.api.Role
import io.projectmagnest.core.users.api.UserId
import io.projectmagnest.core.users.application.port.AccountNoticeRepository
import io.projectmagnest.core.users.application.port.OneTimeLinkRepository
import io.projectmagnest.core.users.application.port.PasswordHasher
import io.projectmagnest.core.users.application.port.UserRepository
import io.projectmagnest.core.users.domain.OneTimeLink
import io.projectmagnest.core.users.domain.Password
import io.projectmagnest.core.users.domain.StoredCredentials
import io.projectmagnest.core.users.domain.User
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

/** Accounts in a list; `disabled` marks users that may not sign in. */
class InMemoryUserRepository : UserRepository {
    val users = mutableListOf<Pair<User, String>>()
    val disabled = mutableSetOf<UserId>()

    override fun anyAdminExists(): Boolean = users.any { Role.ADMIN in it.first.roles }

    override fun insert(
        user: User,
        passwordHash: String,
    ) {
        users += user to passwordHash
    }

    override fun findActive(id: UserId): User? = users.firstOrNull { it.first.id == id && id !in disabled }?.first

    override fun findActiveByUsername(username: String): User? =
        users.map { it.first }.firstOrNull {
            it.username.value.equals(
                username,
                ignoreCase = true,
            ) && it.id !in disabled
        }

    override fun findActiveAdmins(): List<User> =
        users.map { it.first }.filter { Role.ADMIN in it.roles && it.id !in disabled }

    fun passwordHashOf(id: UserId): String = users.first { it.first.id == id }.second

    override fun findCredentials(id: UserId): StoredCredentials? =
        users.firstOrNull { it.first.id == id }?.let { (user, hash) ->
            StoredCredentials(
                user.id,
                hash,
                user.id !in disabled,
            )
        }

    override fun updatePasswordHash(
        id: UserId,
        passwordHash: String,
    ) {
        val index = users.indexOfFirst { it.first.id == id }
        users[index] = users[index].first to passwordHash
    }

    override fun findCredentialsByLogin(login: String): StoredCredentials? =
        users
            .firstOrNull { (user, _) ->
                user.username.value.equals(login, ignoreCase = true) ||
                    user.email?.value.equals(login, ignoreCase = true)
            }?.let { (user, hash) -> StoredCredentials(user.id, hash, user.id !in disabled) }
}

/** "Hashes" as `hash(<password>)` and counts the checks, so tests can see that every answer costs one check. */
class FakePasswordHasher : PasswordHasher {
    var checks = 0

    override fun hash(password: Password): String = "hash(${password.value})"

    override fun matches(
        password: String,
        hash: String,
    ): Boolean {
        checks++
        return hash == "hash($password)"
    }

    override fun matchesNothing(password: String) {
        checks++
    }
}

/** Links with their used and cancelled times. */
class InMemoryOneTimeLinkRepository : OneTimeLinkRepository {
    class Stored(
        val link: OneTimeLink,
        var usedAt: Instant? = null,
        var cancelledAt: Instant? = null,
    ) {
        fun isOpen(now: Instant) = usedAt == null && cancelledAt == null && link.expiresAt > now
    }

    val links = mutableListOf<Stored>()

    override fun insert(link: OneTimeLink) {
        links += Stored(link)
    }

    override fun cancelOpenResetLinks(
        userId: UserId,
        now: Instant,
    ) {
        links.filter { it.link.userId == userId && it.isOpen(now) }.forEach { it.cancelledAt = now }
    }

    override fun findOpenResetLinkUser(
        tokenHash: ByteArray,
        now: Instant,
    ): UserId? = open(tokenHash, now)?.link?.userId

    override fun useResetLink(
        tokenHash: ByteArray,
        now: Instant,
    ): UserId? = open(tokenHash, now)?.also { it.usedAt = now }?.link?.userId

    override fun deleteExpiredBefore(before: Instant): Int {
        val old = links.filter { it.link.expiresAt < before }
        links -= old.toSet()
        return old.size
    }

    private fun open(
        tokenHash: ByteArray,
        now: Instant,
    ) = links.firstOrNull { it.link.tokenHash.contentEquals(tokenHash) && it.isOpen(now) }
}

class InMemoryAccountNoticeRepository : AccountNoticeRepository {
    data class Stored(
        val id: UUID,
        val userId: UserId,
        val kind: AccountNoticeKind,
        val createdAt: Instant,
        var seenAt: Instant? = null,
    )

    val notices = mutableListOf<Stored>()

    override fun insert(
        id: UUID,
        userId: UserId,
        kind: AccountNoticeKind,
        createdAt: Instant,
    ) {
        notices += Stored(id, userId, kind, createdAt)
    }

    override fun findOpen(userId: UserId): List<AccountNotice> =
        notices.filter { it.userId == userId && it.seenAt == null }.sortedBy { it.createdAt }.map {
            AccountNotice(it.id, it.kind)
        }

    override fun markSeen(
        userId: UserId,
        noticeId: UUID,
        now: Instant,
    ) {
        notices.filter { it.id == noticeId && it.userId == userId && it.seenAt == null }.forEach { it.seenAt = now }
    }
}
