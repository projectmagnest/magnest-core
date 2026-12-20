package io.projectmagnest.core.auth.application.usecase

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.projectmagnest.core.auth.domain.HttpsRequiredException
import io.projectmagnest.core.common.error.NotFoundException
import io.projectmagnest.core.users.api.InvitationCheck
import io.projectmagnest.core.users.api.InvitationsFacade
import io.projectmagnest.core.users.api.NewAccount
import io.projectmagnest.core.users.api.Role
import io.projectmagnest.core.users.api.UserId
import io.projectmagnest.core.users.api.UserSummary
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID

@Tag("CORE-USER-2")
class JoinUseCaseTest {
    private val sessions = InMemoryWebSessionRepository()
    private val invitations = FakeInvitations()
    private var httpsRequired = false
    private val join =
        JoinUseCase(
            invitations,
            { httpsRequired },
            StartWebSessionUseCase(
                sessions,
                { _, _ -> },
                Clock.fixed(Instant.parse("2026-12-20T10:00:00Z"), ZoneOffset.UTC),
            ),
        )
    private val account = NewAccount("mark", "Mark", "pw", null)

    @Test
    fun `the new member is signed in at once`() {
        invitations.open["token"] = "Alex"

        join.check("token", secureConnection = false) shouldBe "Alex"
        val started = join.execute(JoinCommand("token", account, secureConnection = false, userAgent = "Firefox"))

        started.session.userId shouldBe
            invitations.joined
                .single()
                .id.value
        sessions.findByTokenHash(started.token.hash())?.id shouldBe started.session.id
    }

    @Test
    fun `nobody is signed in when the invitation does not work`() {
        shouldThrow<NotFoundException> { join.execute(JoinCommand("token", account, false, null)) }
    }

    @Test
    @Tag("CORE-START-6")
    fun `a public server needs HTTPS before the invitation is looked at`() {
        httpsRequired = true
        invitations.open["token"] = "Alex"

        shouldThrow<HttpsRequiredException> { join.check("token", secureConnection = false) }
        shouldThrow<HttpsRequiredException> { join.execute(JoinCommand("token", account, false, null)) }
        invitations.open.keys shouldBe setOf("token")
        join.execute(JoinCommand("token", account, secureConnection = true, userAgent = null))
    }

    private class FakeInvitations : InvitationsFacade {
        val open = mutableMapOf<String, String>()
        val joined = mutableListOf<UserSummary>()

        override fun checkInvitation(token: String) = InvitationCheck(open[token] ?: throw Invalid())

        override fun join(
            token: String,
            account: NewAccount,
        ): UserSummary {
            open.remove(token) ?: throw Invalid()
            return UserSummary(UserId(UUID.randomUUID()), account.username, account.displayName, setOf(Role.MEMBER))
                .also(joined::add)
        }
    }

    private class Invalid : NotFoundException("users.invitation-invalid", "No such invitation.")
}
