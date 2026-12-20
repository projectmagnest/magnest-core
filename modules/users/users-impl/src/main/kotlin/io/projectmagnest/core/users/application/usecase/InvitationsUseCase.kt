package io.projectmagnest.core.users.application.usecase

import io.projectmagnest.core.common.paging.Page
import io.projectmagnest.core.common.paging.PageRequest
import io.projectmagnest.core.users.api.NewAccount
import io.projectmagnest.core.users.api.Role
import io.projectmagnest.core.users.api.UserId
import io.projectmagnest.core.users.application.port.InvitationRepository
import io.projectmagnest.core.users.application.port.PasswordHasher
import io.projectmagnest.core.users.application.port.UserRepository
import io.projectmagnest.core.users.domain.AccountTakenException
import io.projectmagnest.core.users.domain.AdminRequiredException
import io.projectmagnest.core.users.domain.DisplayName
import io.projectmagnest.core.users.domain.EmailAddress
import io.projectmagnest.core.users.domain.Invitation
import io.projectmagnest.core.users.domain.InvitationInvalidException
import io.projectmagnest.core.users.domain.InvitationNotFoundException
import io.projectmagnest.core.users.domain.InvitationSummary
import io.projectmagnest.core.users.domain.LinkToken
import io.projectmagnest.core.users.domain.Password
import io.projectmagnest.core.users.domain.User
import io.projectmagnest.core.users.domain.Username
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.Instant
import java.util.UUID

/**
 * Invitations (CORE-USER-1, 2, 3): admins make, list and cancel links; an invited person joins with one and becomes
 * a Member. There is no other way to get an account (no open registration).
 */
open class InvitationsUseCase(
    private val invitations: InvitationRepository,
    private val users: UserRepository,
    private val passwordHasher: PasswordHasher,
    private val clock: Clock,
    private val newId: () -> UUID = UUID::randomUUID,
) {
    @Transactional
    open fun create(admin: UserId): CreatedInvitationResult {
        requireActiveAdmin(admin)
        val token = LinkToken.generate()
        val invitation = Invitation.create(token, admin, clock.instant())
        invitations.insert(invitation)
        return CreatedInvitationResult(Invitation.path(token), invitation.expiresAt)
    }

    @Transactional(readOnly = true)
    open fun listOpen(request: PageRequest): Page<InvitationSummary> = invitations.listOpen(request, clock.instant())

    @Transactional
    open fun cancel(id: UUID) {
        if (!invitations.cancel(id, clock.instant())) throw InvitationNotFoundException()
    }

    /** The admin who sent the open invitation [token]. */
    @Transactional(readOnly = true)
    open fun check(token: String): User {
        val hash = LinkToken.parse(token)?.hash() ?: throw InvitationInvalidException()
        return invitations.findOpenCreator(hash, clock.instant())?.let(users::findActive)
            ?: throw InvitationInvalidException()
    }

    /**
     * Creates a Member with an invitation. Order: the link first (an invalid link is what the person needs to know),
     * then the fields, then whether username or email are taken, and only then the link is used up and the account
     * stored, all in one transaction: any error leaves the link unused.
     */
    @Transactional
    open fun join(
        token: String,
        account: NewAccount,
    ): User {
        val now = clock.instant()
        val hash = openInvitation(token, now)
        val user = newMember(account, now)
        val password = Password.of(account.password)
        requireNamesFree(user)
        invitations.use(hash, now) ?: throw InvitationInvalidException()
        users.insert(user, passwordHasher.hash(password))
        return user
    }

    /** The hash of [token] when it is an open invitation. */
    private fun openInvitation(
        token: String,
        now: Instant,
    ): ByteArray {
        val hash = LinkToken.parse(token)?.hash()
        if (hash == null || invitations.findOpenCreator(hash, now) == null) throw InvitationInvalidException()
        return hash
    }

    private fun requireNamesFree(user: User) {
        val inUse = users.namesInUse(user.username.value, user.email?.value)
        AccountTakenException.of(usernameTaken = inUse.username, emailTaken = inUse.email)?.let { throw it }
    }

    private fun newMember(
        account: NewAccount,
        now: Instant,
    ) = User(
        id = UserId(newId()),
        username = Username.of(account.username),
        displayName = DisplayName.of(account.displayName),
        email = EmailAddress.ofOptional(account.email),
        roles = setOf(Role.MEMBER),
        createdAt = now,
    )

    private fun requireActiveAdmin(id: UserId) {
        if (users.findActive(id)?.roles?.contains(Role.ADMIN) != true) throw AdminRequiredException()
    }
}

/** [path] is `/join/<token>`, shown once. */
data class CreatedInvitationResult(
    val path: String,
    val expiresAt: Instant,
) {
    override fun toString(): String = "CreatedInvitationResult(expiresAt=$expiresAt)"
}
