package io.projectmagnest.core.auth.application.usecase

import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.projectmagnest.core.auth.application.port.WebSessionRepository
import io.projectmagnest.core.auth.domain.TokenHash
import io.projectmagnest.core.auth.domain.WebSession
import io.projectmagnest.core.users.api.Role
import io.projectmagnest.core.users.api.UserId
import io.projectmagnest.core.users.api.UserSummary
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.UUID

@Tag("CORE-AUTH-3")
class WebSessionUseCasesTest {
    private val start = Instant.parse("2026-12-19T10:00:00Z")
    private val clock = MutableClock(start)
    private val repository = InMemoryWebSessionRepository()
    private val user = UserSummary(UserId(UUID.randomUUID()), "robin", "Robin", setOf(Role.ADMIN, Role.MEMBER))
    private val activeUsers = mutableMapOf(user.id to user)
    private val startSession = StartWebSessionUseCase(repository, clock)
    private val authenticate = AuthenticateWebSessionUseCase(repository, { activeUsers[it] }, clock)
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
        authenticate.execute(started.token.value) shouldBe AuthenticateWebSessionResult.SignedIn(user, renewed = false)
    }

    @Test
    fun `use is recorded and the cookie renewed once a minute`() {
        // given
        val started = startSession.execute(StartWebSessionCommand(user.id, null))

        // when
        clock.now = start.plus(Duration.ofDays(29))
        val result = authenticate.execute(started.token.value)

        // then
        result shouldBe AuthenticateWebSessionResult.SignedIn(user, renewed = true)
        repository.sessions.values
            .single()
            .lastUsedAt shouldBe clock.now
        clock.now = clock.now.plus(Duration.ofDays(29))
        authenticate.execute(started.token.value).shouldBeInstanceOf<AuthenticateWebSessionResult.SignedIn>()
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

    private class MutableClock(
        var now: Instant,
    ) : Clock() {
        override fun getZone(): ZoneId = ZoneOffset.UTC

        override fun withZone(zone: ZoneId): Clock = this

        override fun instant(): Instant = now
    }

    private class InMemoryWebSessionRepository : WebSessionRepository {
        val sessions = mutableMapOf<UUID, WebSession>()

        override fun insert(session: WebSession) {
            sessions[session.id] = session
        }

        override fun findByTokenHash(hash: TokenHash): WebSession? =
            sessions.values.firstOrNull { it.tokenHash == hash }

        override fun recordUse(
            id: UUID,
            at: Instant,
        ) {
            sessions.computeIfPresent(id) { _, session -> session.copy(lastUsedAt = at) }
        }

        override fun delete(id: UUID) {
            sessions.remove(id)
        }
    }
}
