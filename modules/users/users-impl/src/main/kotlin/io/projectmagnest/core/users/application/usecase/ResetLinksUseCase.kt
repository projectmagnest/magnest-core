package io.projectmagnest.core.users.application.usecase

import io.projectmagnest.core.users.api.AccountNoticeKind
import io.projectmagnest.core.users.api.ResetLink
import io.projectmagnest.core.users.api.UserId
import io.projectmagnest.core.users.application.port.AccountNoticeRepository
import io.projectmagnest.core.users.application.port.OneTimeLinkRepository
import io.projectmagnest.core.users.application.port.PasswordHasher
import io.projectmagnest.core.users.application.port.UserRepository
import io.projectmagnest.core.users.domain.LinkToken
import io.projectmagnest.core.users.domain.OneTimeLink
import io.projectmagnest.core.users.domain.Password
import io.projectmagnest.core.users.domain.ResetLinkInvalidException
import io.projectmagnest.core.users.domain.User
import io.projectmagnest.core.users.domain.UserNotFoundException
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.Duration
import java.util.UUID

/**
 * Reset links (CORE-AUTH-10): made by an admin or the server command (CORE-AUTH-12), each works once for 24 hours,
 * and a new one for the same user cancels the older ones. Signing out everywhere is up to the caller (auth).
 */
open class ResetLinksUseCase(
    private val users: UserRepository,
    private val links: OneTimeLinkRepository,
    private val notices: AccountNoticeRepository,
    private val passwordHasher: PasswordHasher,
    private val clock: Clock,
) {
    @Transactional
    open fun create(
        userId: UserId,
        createdBy: UserId?,
    ): ResetLink {
        if (users.findActive(userId) == null) throw UserNotFoundException()
        val now = clock.instant()
        links.cancelOpenResetLinks(userId, now)
        val token = LinkToken.generate()
        val link = OneTimeLink.reset(token, userId, createdBy, now)
        links.insert(link)
        return ResetLink(token.value, link.expiresAt)
    }

    @Transactional(readOnly = true)
    open fun findUser(token: String): User? {
        val parsed = LinkToken.parse(token) ?: return null
        return links.findOpenResetLinkUser(parsed.hash(), clock.instant())?.let(users::findActive)
    }

    /** Checks the new password before the link is used, so a typing mistake does not waste the link. */
    @Transactional
    open fun resetPassword(
        token: String,
        newPassword: String,
    ): UserId {
        val password = Password.of(newPassword)
        val now = clock.instant()
        // A user disabled since the link was made counts as an invalid link; the exception rolls the use back.
        val userId =
            LinkToken
                .parse(token)
                ?.let { links.useResetLink(it.hash(), now) }
                ?.takeIf { users.findActive(it) != null }
                ?: throw ResetLinkInvalidException()
        users.updatePasswordHash(userId, passwordHasher.hash(password))
        notices.insert(UUID.randomUUID(), userId, AccountNoticeKind.PASSWORD_RESET, now)
        return userId
    }

    /** Forgets links that expired more than [KEEP_EXPIRED] ago. Returns how many. */
    @Transactional
    open fun cleanUp(): Int = links.deleteExpiredBefore(clock.instant() - KEEP_EXPIRED)

    companion object {
        /** Ended links stay a week, so an admin can still see that one was made (CORE-USER-7, later). */
        val KEEP_EXPIRED: Duration = Duration.ofDays(7)
    }
}
