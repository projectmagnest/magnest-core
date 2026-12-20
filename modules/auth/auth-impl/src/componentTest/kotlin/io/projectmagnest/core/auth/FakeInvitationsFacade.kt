package io.projectmagnest.core.auth

import io.projectmagnest.core.common.error.NotFoundException
import io.projectmagnest.core.users.api.InvitationCheck
import io.projectmagnest.core.users.api.InvitationsFacade
import io.projectmagnest.core.users.api.NewAccount
import io.projectmagnest.core.users.api.Role
import io.projectmagnest.core.users.api.UserId
import io.projectmagnest.core.users.api.UserSummary
import org.springframework.stereotype.Component
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/** The users context's invitations, in memory: an open invitation is its token and the admin's name. */
@Component
class FakeInvitationsFacade(
    private val users: FakeUsersFacade,
) : InvitationsFacade {
    val invitations = ConcurrentHashMap<String, String>()

    override fun checkInvitation(token: String): InvitationCheck =
        InvitationCheck(invitations[token] ?: throw InvitationInvalid())

    /** Joined users become active users of [FakeUsersFacade], so their session works like a real one. */
    override fun join(
        token: String,
        account: NewAccount,
    ): UserSummary {
        invitations.remove(token) ?: throw InvitationInvalid()
        val user = UserSummary(UserId(UUID.randomUUID()), account.username, account.displayName, setOf(Role.MEMBER))
        users.addUser(user, account.password, account.username)
        return user
    }

    class InvitationInvalid : NotFoundException("users.invitation-invalid", "No such invitation.")
}
