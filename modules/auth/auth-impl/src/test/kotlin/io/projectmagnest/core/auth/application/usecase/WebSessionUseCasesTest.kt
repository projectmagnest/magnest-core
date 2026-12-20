package io.projectmagnest.core.auth.application.usecase

import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.projectmagnest.core.auth.application.port.UserActivity
import io.projectmagnest.core.users.api.Role
import io.projectmagnest.core.users.api.UserId
import io.projectmagnest.core.users.api.UserSummary
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import java.time.Duration
import java.time.Instant
import java.util.UUID

@Tag("CORE-AUTH-3")
class WebSessionUseCasesTest {
    private val start = Instant.parse("2026-12-19T10:00:00Z")
    private val clock = MutableClock(start)
    private val repository = InMemoryWebSessionRepository()
    private val user = UserSummary(UserId(UUID.randomUUID()), "robin", "Robin", setOf(Role.ADMIN, Role.MEMBER))
    private val activeUsers = mutableMapOf(user.id to user)
    private val lastUse = mutableMapOf<UserId, Instant>()
    private val activity = UserActivity { id, at -> lastUse[id] = at }
    private val startSession = StartWebSessionUseCase(repository, activity, clock)
    private val authenticate = AuthenticateWebSessionUseCase(repository, { activeUsers[it] }, activity, clock)
    private val end = EndWebSessionUseCase(repository)

    @Test
    fun `a started session signs the browser in and stores only the hash`() {
        // when
        val started = startSession.execute(StartWebSessionCommand(user.id, "Firefox"))

        // then
        repository.sessions.values
            .single()
            .tokenHash shouldBe started.token.hash()
        repository.sessions.values
            .single()
            .browser shouldBe "Firefox"
        authenticate.execute(started.token.value) shouldBe
            AuthenticateWebSessionResult.SignedIn(user, started.session.id, renewed = false)
    }

    @Test
    fun `use is recorded and the cookie renewed once a minute`() {
        // given
        val started = startSession.execute(StartWebSessionCommand(user.id, null))

        // when
        clock.now = start.plus(Duration.ofDays(29))
        val result = authenticate.execute(started.token.value)

        // then
        result shouldBe AuthenticateWebSessionResult.SignedIn(user, started.session.id, renewed = true)
        repository.sessions.values
            .single()
            .lastUsedAt shouldBe clock.now
        clock.now = clock.now.plus(Duration.ofDays(29))
        authenticate.execute(started.token.value).shouldBeInstanceOf<AuthenticateWebSessionResult.SignedIn>()
    }

    @Test
    @Tag("CORE-USER-4")
    fun `signing in and using a session count as the user's last use, at most once a minute`() {
        // when
        val started = startSession.execute(StartWebSessionCommand(user.id, null))

        // then
        lastUse[user.id] shouldBe start

        // when: within the minute nothing is written, after it the new time is
        clock.now = start.plusSeconds(30)
        authenticate.execute(started.token.value)
        lastUse[user.id] shouldBe start
        clock.now = start.plusSeconds(61)
        authenticate.execute(started.token.value)
        lastUse[user.id] shouldBe clock.now
    }

    @Test
    fun `a session unused for 30 days ends`() {
        // given
        val started = startSession.execute(StartWebSessionCommand(user.id, null))

        // when
        clock.now = start.plus(Duration.ofDays(30))

        // then
        authenticate.execute(started.token.value) shouldBe AuthenticateWebSessionResult.Ended
        repository.sessions.values.shouldBeEmpty()
    }

    @Test
    fun `a session of a disabled or deleted user ends`() {
        val started = startSession.execute(StartWebSessionCommand(user.id, null))
        activeUsers.clear()

        authenticate.execute(started.token.value) shouldBe AuthenticateWebSessionResult.Ended
        repository.sessions.values.shouldBeEmpty()
    }

    @Test
    fun `signing out ends access in that browser at once`() {
        // given
        val started = startSession.execute(StartWebSessionCommand(user.id, null))

        // when
        end.execute(started.token.value)

        // then
        authenticate.execute(started.token.value) shouldBe AuthenticateWebSessionResult.Ended
    }

    @Test
    fun `no or a malformed cookie means signed out`() {
        authenticate.execute(null) shouldBe AuthenticateWebSessionResult.SignedOut
        authenticate.execute("garbage") shouldBe AuthenticateWebSessionResult.SignedOut
        end.execute("garbage")
    }
}
