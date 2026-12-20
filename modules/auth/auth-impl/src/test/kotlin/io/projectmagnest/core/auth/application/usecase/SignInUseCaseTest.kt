package io.projectmagnest.core.auth.application.usecase

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.projectmagnest.core.auth.domain.HttpsRequiredException
import io.projectmagnest.core.auth.domain.LoginKey
import io.projectmagnest.core.auth.domain.TooManySignInAttemptsException
import io.projectmagnest.core.auth.domain.WrongLoginException
import io.projectmagnest.core.users.api.Role
import io.projectmagnest.core.users.api.UserId
import io.projectmagnest.core.users.api.UserSummary
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import java.time.Duration
import java.time.Instant
import java.util.UUID

class SignInUseCaseTest {
    private val start = Instant.parse("2026-12-20T10:00:00Z")
    private val clock = MutableClock(start)
    private val sessions = InMemoryWebSessionRepository()
    private val failedSignIns = InMemoryFailedSignInStore()
    private val passwords = FakePasswordChecker()
    private var httpsRequired = false
    private val useCase =
        SignInUseCase(
            { httpsRequired },
            passwords,
            CountFailedAttemptsUseCase(failedSignIns, clock),
            InMemorySecondFactorRepository(),
            InMemoryPendingSignInRepository(),
            StartWebSessionUseCase(sessions, { _, _ -> }, clock),
            clock,
        )
    private val robin = UserSummary(UserId(UUID.randomUUID()), "robin", "Robin", setOf(Role.MEMBER))

    init {
        passwords.add(robin, "secret", "robin", "robin@example.com")
    }

    @Test
    @Tag("CORE-AUTH-1")
    fun `the right password signs the browser in`() {
        // when
        val result = useCase.execute(command("robin", "secret"))

        // then
        result.shouldBeInstanceOf<SignInResult.SignedIn>().user shouldBe robin
        sessions.sessions.values
            .single()
            .tokenHash shouldBe result.token.hash()
        sessions.sessions.values
            .single()
            .browser shouldBe "Firefox"
    }

    @Test
    @Tag("CORE-AUTH-1")
    fun `a wrong password, an unknown login and a disabled account give the same answer`() {
        // given
        val other = UserSummary(UserId(UUID.randomUUID()), "kim", "Kim", setOf(Role.MEMBER))
        passwords.add(other, "secret", "kim")
        passwords.inactive += other.id.value

        // then
        val codes =
            listOf(command("robin", "wrong"), command("nobody", "secret"), command("kim", "secret")).map {
                shouldThrow<WrongLoginException> { useCase.execute(it) }.code
            }
        codes shouldBe List(3) { "auth.wrong-login" }
        sessions.sessions.values.shouldBeEmpty()
    }

    @Test
    @Tag("CORE-AUTH-2")
    fun `after 5 wrong attempts the next one has to wait, without checking the password`() {
        // given
        repeat(5) { shouldThrow<WrongLoginException> { useCase.execute(command("robin", "wrong")) } }
        val checksBefore = passwords.passwordChecks

        // when
        val refused = shouldThrow<TooManySignInAttemptsException> { useCase.execute(command("robin", "secret")) }

        // then
        refused.code shouldBe "auth.too-many-attempts"
        refused.retryAfter shouldBe Duration.ofSeconds(30)
        passwords.passwordChecks shouldBe checksBefore
    }

    @Test
    @Tag("CORE-AUTH-2")
    fun `each further wrong attempt waits longer, up to 15 minutes`() {
        val waits =
            (1..12).mapNotNull {
                shouldThrow<WrongLoginException> { useCase.execute(command("robin", "wrong")) }
                failedSignIns.rows.values
                    .single()
                    .first
                    .waitLeft(clock.now)
                    ?.also { wait -> clock.now = clock.now.plus(wait) }
                    ?.toSeconds()
            }

        waits shouldBe listOf(30L, 60L, 120L, 240L, 480L, 900L, 900L, 900L)
    }

    @Test
    @Tag("CORE-AUTH-2")
    fun `username and email address share one count for the account`() {
        repeat(3) { shouldThrow<WrongLoginException> { useCase.execute(command("robin", "wrong")) } }
        repeat(2) { shouldThrow<WrongLoginException> { useCase.execute(command("ROBIN@example.com", "wrong")) } }

        shouldThrow<TooManySignInAttemptsException> { useCase.execute(command("robin", "secret")) }
        failedSignIns.rows.keys
            .single()
            .first shouldBe LoginKey.forAccount(robin.id.value)
    }

    @Test
    @Tag("CORE-AUTH-2")
    fun `a stranger guessing from elsewhere does not lock the owner out`() {
        // given
        repeat(10) { runCatching { useCase.execute(command("robin", "wrong", "203.0.113.9")) } }
        shouldThrow<TooManySignInAttemptsException> { useCase.execute(command("robin", "secret", "203.0.113.9")) }

        // then
        useCase.execute(command("robin", "secret", "192.168.1.20")).shouldBeInstanceOf<SignInResult.SignedIn>()
    }

    @Test
    @Tag("CORE-AUTH-2")
    fun `addresses of one IPv6 network count as one`() {
        repeat(5) {
            shouldThrow<WrongLoginException> { useCase.execute(command("robin", "wrong", "2001:db8:1:2::$it")) }
        }

        shouldThrow<TooManySignInAttemptsException> { useCase.execute(command("robin", "secret", "2001:db8:1:2::99")) }
    }

    @Test
    @Tag("CORE-AUTH-2")
    fun `a login that does not exist is slowed down the same way`() {
        repeat(5) { shouldThrow<WrongLoginException> { useCase.execute(command("nobody", "guess")) } }

        shouldThrow<TooManySignInAttemptsException> { useCase.execute(command("NOBODY", "guess")) }
            .retryAfter shouldBe Duration.ofSeconds(30)
    }

    @Test
    @Tag("CORE-AUTH-2")
    fun `a right password forgets the wrong attempts`() {
        repeat(4) { shouldThrow<WrongLoginException> { useCase.execute(command("robin", "wrong")) } }

        useCase.execute(command("robin", "secret"))

        failedSignIns.rows.keys.shouldBeEmpty()
    }

    @Test
    @Tag("CORE-AUTH-2")
    fun `wrong attempts do not sign out a browser that is already signed in`() {
        // given
        useCase.execute(command("robin", "secret", "192.168.1.20"))

        // when
        repeat(10) { runCatching { useCase.execute(command("robin", "wrong", "203.0.113.9")) } }

        // then
        sessions.sessions.values shouldHaveSize 1
    }

    @Test
    @Tag("CORE-START-6")
    fun `a public server refuses passwords over plain HTTP before checking them`() {
        httpsRequired = true

        shouldThrow<HttpsRequiredException> { useCase.execute(command("robin", "secret")) }.code shouldBe
            "auth.https-required"
        passwords.passwordChecks shouldBe 0
        useCase.execute(command("robin", "secret", secure = true)).shouldBeInstanceOf<SignInResult.SignedIn>()
    }

    private fun command(
        login: String,
        password: String,
        address: String = "192.168.1.20",
        secure: Boolean = false,
    ) = SignInCommand(login, password, secure, address, "Firefox")
}
