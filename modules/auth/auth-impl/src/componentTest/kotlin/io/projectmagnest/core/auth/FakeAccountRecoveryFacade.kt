package io.projectmagnest.core.auth

import io.projectmagnest.core.common.error.NotFoundException
import io.projectmagnest.core.users.api.AccountNotice
import io.projectmagnest.core.users.api.AccountNoticeKind
import io.projectmagnest.core.users.api.AccountRecoveryFacade
import io.projectmagnest.core.users.api.ResetLink
import io.projectmagnest.core.users.api.UserId
import io.projectmagnest.core.users.api.UserSummary
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList

/** The users context's reset links and notices, in memory: a link is its token, the password goes to [newPasswords]. */
@org.springframework.stereotype.Component
class FakeAccountRecoveryFacade : AccountRecoveryFacade {
    /** Open links: token → user. */
    val links = ConcurrentHashMap<String, UserSummary>()
    val newPasswords = ConcurrentHashMap<UserId, String>()
    val notices = CopyOnWriteArrayList<Triple<UUID, UserId, AccountNoticeKind>>()

    fun addLink(
        token: String,
        user: UserSummary,
    ) {
        links[token] = user
    }

    override fun createResetLink(
        id: UserId,
        createdBy: UserId?,
    ): ResetLink = throw UnsupportedOperationException()

    override fun checkResetLink(token: String): UserSummary = links[token] ?: throw LinkInvalid()

    override fun resetPassword(
        token: String,
        newPassword: String,
    ): UserId {
        val user = links.remove(token) ?: throw LinkInvalid()
        newPasswords[user.id] = newPassword
        addNotice(user.id, AccountNoticeKind.PASSWORD_RESET)
        return user.id
    }

    override fun openNotices(id: UserId): List<AccountNotice> =
        notices.filter { it.second == id }.map { AccountNotice(it.first, it.third) }

    override fun addNotice(
        id: UserId,
        kind: AccountNoticeKind,
    ) {
        notices += Triple(UUID.randomUUID(), id, kind)
    }

    override fun markNoticeSeen(
        id: UserId,
        noticeId: UUID,
    ) {
        notices.removeIf { it.first == noticeId && it.second == id }
    }

    class LinkInvalid : NotFoundException("users.link-invalid", "No such link.")
}
