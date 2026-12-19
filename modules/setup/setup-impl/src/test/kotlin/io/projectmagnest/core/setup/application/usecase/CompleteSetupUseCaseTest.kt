package io.projectmagnest.core.setup.application.usecase

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.projectmagnest.core.auth.api.SessionCookie
import io.projectmagnest.core.setup.api.InstallationType
import io.projectmagnest.core.setup.domain.HttpsRequiredException
import io.projectmagnest.core.setup.domain.Installation
import io.projectmagnest.core.setup.domain.InstallationSettings
import io.projectmagnest.core.setup.domain.SetupAlreadyCompletedException
import io.projectmagnest.core.setup.domain.SetupCode
import io.projectmagnest.core.setup.domain.TooManySetupAttemptsException
import io.projectmagnest.core.setup.domain.WrongSetupCodeException
import io.projectmagnest.core.users.api.NewAccount
import io.projectmagnest.core.users.api.Role
import io.projectmagnest.core.users.api.UserId
import io.projectmagnest.core.users.api.UserSummary
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import java.time.Duration
import java.time.Instant
import java.util.UUID

class CompleteSetupUseCaseTest {
    private val now = Instant.parse("2026-12-19T10:00:00Z")
    private val clock = MutableClock(now)
    private val repository = InMemoryInstallationRepository(Installation(UUID.randomUUID(), now.minusSeconds(60)))
    private val attempts = InMemoryAttemptStore()
    private val code = SetupCode.of("7K2D-9QXM-4HB1")
    private val createdAccounts = mutableListOf<NewAccount>()
    private val startedSessions = mutableListOf<Pair<UserId, Boolean>>()
    private val account = NewAccount("robin", "Robin", "secret", null)

    private fun useCase(type: InstallationType) =
        CompleteSetupUseCase(
            access = CheckSetupAccessUseCase(InstallationSettings(type), { code }, attempts, clock),
            repository = repository,
            firstAdmin = { account ->
                createdAccounts += account
                UserSummary(
                    UserId(UUID.randomUUID()),
                    account.username,
                    account.displayName,
                    setOf(Role.ADMIN, Role.MEMBER),
                )
            },
            sessions = { userId, _, secure ->
                startedSessions += userId to secure
                SessionCookie("magnest_session", "token", Duration.ofDays(30), secure)
            },
            clock = clock,
        )

    private fun command(
        setupCode: String? = null,
        secure: Boolean = false,
        address: String = "192.168.1.20",
    ) = CompleteSetupCommand(setupCode, account, secure, address, "Firefox")

    @Test
    @Tag("CORE-START-3")
    fun `a home server creates the admin and signs them in, without a code`() {
        // when
        val result = useCase(InstallationType.HOME).execute(command())

        // then
        createdAccounts shouldBe listOf(account)
        startedSessions shouldBe listOf(result.admin.id to false)
        result.sessionCookie.value shouldBe "token"
        repository.stored?.setupCompletedAt shouldBe now
    }

    @Test
    @Tag("CORE-START-5")
    fun `setup works only once`() {
        // given
        useCase(InstallationType.HOME).execute(command())

        // when / then
        shouldThrow<SetupAlreadyCompletedException> { useCase(InstallationType.HOME).execute(command()) }
        createdAccounts.size shouldBe 1
    }

    @Test
    @Tag("CORE-START-5")
    fun `the installation row is locked before anything is checked or created`() {
        useCase(InstallationType.HOME).execute(command())

        repository.locks shouldBe 1
    }

    @Test
    @Tag("CORE-START-6")
    fun `a public server refuses setup over plain HTTP`() {
        shouldThrow<HttpsRequiredException> {
            useCase(
                InstallationType.PUBLIC,
            ).execute(command(setupCode = code.display))
        }.code shouldBe "setup.https-required"
        createdAccounts.shouldBeEmpty()
    }

    @Test
    @Tag("CORE-START-6")
    fun `a home server works over plain HTTP`() {
        useCase(InstallationType.HOME).execute(command(secure = false)).admin.username shouldBe "robin"
    }

    @Test
    @Tag("CORE-START-4")
    fun `a public server creates the admin with the right code over HTTPS`() {
        val result = useCase(InstallationType.PUBLIC).execute(command(setupCode = "7k2d 9qxm 4hb1", secure = true))

        result.sessionCookie.secure shouldBe true
        createdAccounts shouldBe listOf(account)
    }

    @Test
    @Tag("CORE-START-4")
    fun `without the right code no admin is created`() {
        val publicSetup = useCase(InstallationType.PUBLIC)

        shouldThrow<WrongSetupCodeException> { publicSetup.execute(command(setupCode = null, secure = true)) }
        shouldThrow<WrongSetupCodeException> {
            publicSetup.execute(
                command(setupCode = "AAAA-AAAA-AAAA", secure = true),
            )
        }
        createdAccounts.shouldBeEmpty()
        repository.stored?.setupCompletedAt.shouldBeNull()
    }

    @Test
    @Tag("CORE-START-4")
    fun `repeated wrong codes are slowed down, even when the right code follows`() {
        // given
        val publicSetup = useCase(InstallationType.PUBLIC)
        repeat(
            5,
        ) { shouldThrow<WrongSetupCodeException> { publicSetup.execute(command("WRONG-WRONG-1", secure = true)) } }

        // when / then
        shouldThrow<TooManySetupAttemptsException> { publicSetup.execute(command(code.display, secure = true)) }
            .retryAfter shouldBe Duration.ofSeconds(30)
        createdAccounts.shouldBeEmpty()

        // after the wait the right code works and the count is reset
        clock.now = now.plusSeconds(30)
        publicSetup.execute(command(code.display, secure = true))
        attempts.attempts shouldBe emptyMap()
    }

    @Test
    @Tag("CORE-START-4")
    fun `wrong codes from one address do not block another`() {
        val publicSetup = useCase(InstallationType.PUBLIC)
        repeat(5) {
            shouldThrow<WrongSetupCodeException> {
                publicSetup.execute(command("WRONG", secure = true, address = "2001:db8:1:2::1"))
            }
        }

        // the same /64 network is blocked ...
        shouldThrow<TooManySetupAttemptsException> {
            publicSetup.execute(command(code.display, secure = true, address = "2001:db8:1:2::99"))
        }
        // ... the owner elsewhere is not
        publicSetup.execute(command(code.display, secure = true, address = "203.0.113.5")).admin.username shouldBe
            "robin"
    }

    @Test
    @Tag("CORE-START-4")
    fun `a home server ignores the code field`() {
        useCase(InstallationType.HOME).execute(command(setupCode = "anything")).admin.username shouldBe "robin"
    }
}
