package io.projectmagnest.core.users.application.usecase

import io.projectmagnest.core.common.paging.CursorCodec
import io.projectmagnest.core.common.paging.Page
import io.projectmagnest.core.common.paging.PageRequest
import io.projectmagnest.core.users.api.AccountAccess
import io.projectmagnest.core.users.api.AccountNotice
import io.projectmagnest.core.users.api.AccountNoticeKind
import io.projectmagnest.core.users.api.Role
import io.projectmagnest.core.users.api.UserId
import io.projectmagnest.core.users.application.port.AccountNoticeRepository
import io.projectmagnest.core.users.application.port.InvitationRepository
import io.projectmagnest.core.users.application.port.OneTimeLinkRepository
import io.projectmagnest.core.users.application.port.PasswordHasher
import io.projectmagnest.core.users.application.port.UserAdministrationRepository
import io.projectmagnest.core.users.application.port.UserDeletionRepository
import io.projectmagnest.core.users.application.port.UserRepository
import io.projectmagnest.core.users.domain.Deletion
import io.projectmagnest.core.users.domain.Invitation
import io.projectmagnest.core.users.domain.InvitationSummary
import io.projectmagnest.core.users.domain.ManagedUser
import io.projectmagnest.core.users.domain.NamesInUse
import io.projectmagnest.core.users.domain.OneTimeLink
import io.projectmagnest.core.users.domain.Password
import io.projectmagnest.core.users.domain.StoredCredentials
import io.projectmagnest.core.users.domain.User
import io.projectmagnest.core.users.domain.UserCounts
import io.projectmagnest.core.users.domain.UserListing
import io.projectmagnest.core.users.domain.UserSearch
import io.projectmagnest.core.users.domain.UserStatus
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

    override fun namesInUse(
        username: String,
        email: String?,
    ) = NamesInUse(
        username =
            users.any {
                it.first.username.value
                    .equals(username, ignoreCase = true)
            },
        email =
            email != null &&
                users.any {
                    it.first.email
                        ?.value
                        .equals(email, ignoreCase = true)
                },
    )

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

/**
 * Invitations in a list. The creator check asks [users], like the real repository's SQL. Paging is simple: the
 * cursor holds the index of the next item (the real keyset paging is tested in platform:persistence).
 */
class InMemoryInvitationRepository(
    private val users: UserRepository,
) : InvitationRepository {
    class Stored(
        val invitation: Invitation,
        var usedAt: Instant? = null,
        var cancelledAt: Instant? = null,
    ) {
        fun isOpen(now: Instant) = usedAt == null && cancelledAt == null && invitation.expiresAt > now
    }

    val invitations = mutableListOf<Stored>()

    /** Every admin whose open invitations were cancelled, in order. */
    val cancelledFor = mutableListOf<UserId>()

    override fun insert(invitation: Invitation) {
        invitations += Stored(invitation)
    }

    override fun listOpen(
        request: PageRequest,
        now: Instant,
    ): Page<InvitationSummary> {
        val all =
            invitations.filter { it.isOpen(now) }.sortedByDescending { it.invitation.createdAt }.map {
                val invitation = it.invitation
                InvitationSummary(
                    invitation.id,
                    invitation.tokenStart,
                    invitation.createdAt,
                    invitation.expiresAt,
                    invitation.createdBy,
                    users.findActive(invitation.createdBy)?.displayName?.value ?: "?",
                )
            }
        val start = request.after?.let { CursorCodec.decode(it, FINGERPRINT, 1).single().toInt() } ?: 0
        val items = all.drop(start).take(request.limit)
        val end = start + items.size
        return Page(items, if (end < all.size) CursorCodec.encode(FINGERPRINT, listOf(end.toString())) else null)
    }

    override fun cancel(
        id: UUID,
        now: Instant,
    ): Boolean =
        invitations.firstOrNull { it.invitation.id == id && it.isOpen(now) }?.also { it.cancelledAt = now } != null

    override fun cancelAllBy(
        admin: UserId,
        now: Instant,
    ): Int {
        cancelledFor += admin
        return invitations
            .filter { it.invitation.createdBy == admin && it.isOpen(now) }
            .onEach { it.cancelledAt = now }
            .size
    }

    override fun findOpenCreator(
        tokenHash: ByteArray,
        now: Instant,
    ): UserId? = open(tokenHash, now)?.invitation?.createdBy

    override fun use(
        tokenHash: ByteArray,
        now: Instant,
    ): UserId? = open(tokenHash, now)?.also { it.usedAt = now }?.invitation?.createdBy

    private fun open(
        tokenHash: ByteArray,
        now: Instant,
    ) = invitations.firstOrNull {
        it.invitation.tokenHash.contentEquals(tokenHash) &&
            it.isOpen(now) &&
            users.findActive(it.invitation.createdBy)?.roles?.contains(Role.ADMIN) == true
    }

    private companion object {
        const val FINGERPRINT = "fake"
    }
}

/** Accounts in memory, sorted by name; counts the administration locks taken. */
class InMemoryUserAdministration : UserAdministrationRepository {
    private val users = mutableMapOf<UserId, ManagedUser>()
    var locks = 0
    var lastSearch: UserSearch? = null

    fun add(
        username: String,
        admin: Boolean = false,
    ): UserId {
        val id = UserId(UUID.randomUUID())
        val roles = if (admin) setOf(Role.ADMIN, Role.MEMBER) else setOf(Role.MEMBER)
        users[id] = ManagedUser(id, username, username, roles, UserStatus.ACTIVE, Instant.EPOCH, null)
        return id
    }

    fun setStatus(
        id: UserId,
        status: UserStatus,
    ) {
        users[id] = users.getValue(id).copy(status = status)
    }

    fun update(
        id: UserId,
        change: (ManagedUser) -> ManagedUser,
    ) {
        users[id] = change(users.getValue(id))
    }

    fun remove(id: UserId) {
        users.remove(id)
    }

    fun all(): List<ManagedUser> = users.values.toList()

    override fun lockAdministration() {
        locks++
    }

    override fun list(
        listing: UserListing,
        search: UserSearch?,
        request: PageRequest,
        deletedAfter: Instant,
    ): Page<ManagedUser> {
        lastSearch = search
        val items =
            when (listing) {
                UserListing.CURRENT -> {
                    users.values.filter { it.deletion == null }.sortedBy { it.displayName }
                }

                UserListing.DELETED -> {
                    users.values
                        .filter { it.deletion?.deletedAt?.isAfter(deletedAfter) == true }
                        .sortedByDescending { it.deletion!!.deletedAt }
                }
            }
        return Page(items, null)
    }

    override fun counts(deletedAfter: Instant) =
        UserCounts(
            users.values.count { it.deletion == null },
            users.values.count { it.deletion?.deletedAt?.isAfter(deletedAfter) == true },
        )

    override fun find(id: UserId) = users[id]

    override fun countActiveAdmins() = users.values.count { it.isActiveAdmin }

    override fun grantAdmin(id: UserId) {
        users[id] = users.getValue(id).let { it.copy(roles = it.roles + Role.ADMIN) }
    }

    override fun revokeAdmin(id: UserId) {
        users[id] = users.getValue(id).let { it.copy(roles = it.roles - Role.ADMIN) }
    }

    override fun setDisabledAt(
        id: UserId,
        at: Instant?,
    ) = setStatus(id, if (at == null) UserStatus.ACTIVE else UserStatus.DISABLED)

    override fun recordUse(
        id: UserId,
        at: Instant,
    ) {
        val user = users.getValue(id)
        if (user.lastUsedAt == null || user.lastUsedAt < at) users[id] = user.copy(lastUsedAt = at)
    }
}

/** Deletion on top of [InMemoryUserAdministration]: a deleted user remembers whether it was disabled. */
class InMemoryUserDeletions(
    private val users: InMemoryUserAdministration,
) : UserDeletionRepository {
    private val disabledBefore = mutableMapOf<UserId, Boolean>()
    val removed = mutableListOf<UserId>()

    override fun markDeleted(
        id: UserId,
        at: Instant,
        by: UserId,
        byName: String,
    ) {
        users.update(id) {
            disabledBefore[id] = it.status == UserStatus.DISABLED
            it.copy(status = UserStatus.DELETED, deletion = Deletion(at, by, byName))
        }
    }

    override fun clearDeletion(id: UserId) {
        val disabled = disabledBefore.remove(id) == true
        users.update(id) { it.copy(status = if (disabled) UserStatus.DISABLED else UserStatus.ACTIVE, deletion = null) }
    }

    override fun findDeletedBefore(
        before: Instant,
        limit: Int,
    ): List<UserId> =
        users
            .all()
            .filter { it.deletion?.deletedAt?.isBefore(before) == true }
            .sortedBy { it.deletion!!.deletedAt }
            .take(limit)
            .map { it.id }

    override fun delete(id: UserId) {
        users.remove(id)
        removed += id
    }
}

/** Second factors as auth would report them; turning one off forgets it. */
class FakeAccountAccess(
    private val since: MutableMap<UserId, Instant> = mutableMapOf(),
) : AccountAccess {
    override fun secondFactorSince(users: Collection<UserId>): Map<UserId, Instant> = since.filterKeys { it in users }

    override fun turnOffSecondFactor(id: UserId): Boolean = since.remove(id) != null
}
