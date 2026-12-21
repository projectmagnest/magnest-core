package io.projectmagnest.core.auth.application.usecase

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.projectmagnest.core.auth.domain.BrowserName
import io.projectmagnest.core.auth.domain.DeviceNotFoundException
import io.projectmagnest.core.auth.domain.SessionToken
import io.projectmagnest.core.auth.domain.TooManySignInAttemptsException
import io.projectmagnest.core.auth.domain.WebSession
import io.projectmagnest.core.auth.domain.WrongPasswordException
import io.projectmagnest.core.users.api.Role
import io.projectmagnest.core.users.api.UserId
import io.projectmagnest.core.users.api.UserSummary
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import java.time.Duration
import java.time.Instant
import java.util.UUID

class PasswordAndDevicesUseCasesTest {
    private val now = Instant.parse("2026-12-20T10:00:00Z")
    private val clock = MutableClock(now)
    private val sessions = InMemoryWebSessionRepository()
    private val pendingSignIns = InMemoryPendingSignInRepository()
    private val passwords = FakePasswordChecker()
    private val attempts = CountFailedAttemptsUseCase(InMemoryFailedSignInStore(), clock)
    private val tokens = InMemoryAccessTokenRepository()
    private val signOut = signOutEverywhere(sessions, pendingSignIns, tokens)
    private val changePassword = ChangePasswordUseCase(ConfirmPasswordUseCase(passwords, attempts), passwords, signOut)
    private val devices = ManageDevicesUseCase(sessions, tokens, signOut)
    private val robin = UserSummary(UserId(UUID.randomUUID()), "robin", "Robin", setOf(Role.MEMBER))
    private val id = robin.id.value
    private val kimId = UUID.randomUUID()

    init {
        passwords.add(robin, "old", "robin")
    }

    @Test
    @Tag("CORE-AUTH-9")
    fun `changing the password keeps this browser and signs out every other one`() {
        // given
        val here = session(id, Duration.ZERO)
        val other = session(id, Duration.ofDays(1))
        val kims = session(kimId, Duration.ZERO)

        // when
        changePassword.execute(ChangePasswordCommand(id, "old", "new", here, "10.0.0.1"))

        // then
        sessions.sessions.keys shouldBe setOf(here, kims)
        passwords.verifyPassword(id, "new") shouldBe true
    }

    @Test
    @Tag("CORE-AUTH-9")
    fun `the current password is required, and guessing it is slowed down`() {
        // given
        val here = session(id, Duration.ZERO)
        val other = session(id, Duration.ofDays(1))

        // then
        repeat(5) {
            shouldThrow<WrongPasswordException> {
                changePassword.execute(ChangePasswordCommand(id, "wrong", "new", here, "10.0.0.1"))
            }.code shouldBe "auth.wrong-password"
        }
        shouldThrow<TooManySignInAttemptsException> {
            changePassword.execute(ChangePasswordCommand(id, "old", "new", here, "10.0.0.1"))
        }
        sessions.sessions.keys shouldBe setOf(here, other)
        passwords.verifyPassword(id, "old") shouldBe true
    }

    @Test
    @Tag("CORE-AUTH-8")
    fun `devices list this browser first, then by last use, with readable names`() {
        // given
        val old =
            session(id, Duration.ofDays(21), "Mozilla/5.0 (Windows NT 10.0; rv:133.0) Gecko/20100101 Firefox/133.0")
        val here =
            session(id, Duration.ofHours(1), "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) Version/18.1 Safari/605")
        val recent = session(id, Duration.ZERO, null)
        session(kimId, Duration.ZERO)

        // when
        val list = devices.list(id, here)

        // then
        list.map { it.id } shouldContainExactly listOf(here, recent, old)
        list.map { it.current } shouldContainExactly listOf(true, false, false)
        list.map { it.name } shouldContainExactly
            listOf(BrowserName("Safari", "macOS"), BrowserName(null, null), BrowserName("Firefox", "Windows"))
    }

    @Test
    @Tag("CORE-AUTH-8")
    fun `signing out one device ends only it, and only for its own user`() {
        // given
        val here = session(id, Duration.ZERO)
        val other = session(id, Duration.ofDays(1))
        val kims = session(kimId, Duration.ZERO)

        // then
        shouldThrow<DeviceNotFoundException> { devices.signOut(id, kims) }.code shouldBe "auth.device-not-found"
        devices.signOut(id, other)
        sessions.sessions.keys shouldBe setOf(here, kims)
        shouldThrow<DeviceNotFoundException> { devices.signOut(id, other) }
    }

    @Test
    @Tag("CORE-AUTH-8")
    fun `signing out all others keeps this browser`() {
        val here = session(id, Duration.ZERO)
        session(id, Duration.ofDays(1))
        session(id, Duration.ofDays(2))
        val kims = session(kimId, Duration.ZERO)

        devices.signOutOthers(id, here)

        sessions.sessions.keys shouldBe setOf(here, kims)
    }

    private fun session(
        userId: UUID,
        unusedFor: Duration,
        userAgent: String? = "Firefox",
    ): UUID {
        val lastUsed = now.minus(unusedFor)
        val session =
            WebSession(
                UUID.randomUUID(),
                userId,
                SessionToken.generate().hash(),
                userAgent,
                lastUsed.minusSeconds(60),
                lastUsed,
            )
        sessions.insert(session)
        return session.id
    }
}
