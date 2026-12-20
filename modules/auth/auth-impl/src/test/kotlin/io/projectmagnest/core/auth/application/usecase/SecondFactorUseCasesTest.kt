package io.projectmagnest.core.auth.application.usecase

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.projectmagnest.core.auth.domain.NoSecondFactorSetupException
import io.projectmagnest.core.auth.domain.RecoveryCode
import io.projectmagnest.core.auth.domain.SecondFactorAlreadyOnException
import io.projectmagnest.core.auth.domain.SecondFactorOffException
import io.projectmagnest.core.auth.domain.SecondFactorUnreadableException
import io.projectmagnest.core.auth.domain.SessionToken
import io.projectmagnest.core.auth.domain.SignInExpiredException
import io.projectmagnest.core.auth.domain.TooManySignInAttemptsException
import io.projectmagnest.core.auth.domain.Totp
import io.projectmagnest.core.auth.domain.TotpSecret
import io.projectmagnest.core.auth.domain.WrongCodeException
import io.projectmagnest.core.auth.domain.WrongPasswordException
import io.projectmagnest.core.auth.domain.WrongSignInCodeException
import io.projectmagnest.core.users.api.Role
import io.projectmagnest.core.users.api.UserId
import io.projectmagnest.core.users.api.UserSummary
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import java.time.Duration
import java.time.Instant
import java.util.UUID

class SecondFactorUseCasesTest {
    private val clock = MutableClock(Instant.parse("2026-12-20T10:00:00Z"))
    private val sessions = InMemoryWebSessionRepository()
    private val failedSignIns = InMemoryFailedSignInStore()
    private val passwords = FakePasswordChecker()
    private val secondFactors = InMemorySecondFactorRepository()
    private val recoveryCodes = InMemoryRecoveryCodeRepository()
    private val pendingSignIns = InMemoryPendingSignInRepository()
    private val cipher = ReversingCipher()
    private val attempts = CountFailedAttemptsUseCase(failedSignIns, clock)
    private val verify = VerifySecondFactorUseCase(secondFactors, recoveryCodes, cipher, clock)
    private val startWebSession = StartWebSessionUseCase(sessions, { _, _ -> }, clock)
    private val secret = TotpSecret.generate()
    private val manage =
        ManageSecondFactorUseCase(
            secondFactors,
            recoveryCodes,
            cipher,
            ConfirmPasswordUseCase(passwords, attempts),
            attempts,
            verify,
            clock,
            newSecret = { secret },
        )
    private val signIn =
        SignInUseCase({ false }, passwords, attempts, secondFactors, pendingSignIns, startWebSession, clock)
    private val completeSignIn =
        CompleteSignInUseCase({ false }, pendingSignIns, attempts, verify, { robin }, startWebSession, clock)
    private val robin = UserSummary(UserId(UUID.randomUUID()), "robin", "Robin", setOf(Role.MEMBER))
    private val id = robin.id.value

    init {
        passwords.add(robin, "secret", "robin")
    }

    @Test
    @Tag("CORE-AUTH-4")
    fun `the second factor works only after a right first code, and the secret is stored encrypted`() {
        // when
        val setup = manage.start(id, "robin")

        // then
        setup.secret shouldBe secret.base32()
        manage.status(id).enabled shouldBe false
        secondFactors.rows.getValue(id).encryptedSecret shouldNotBe secret.bytes
        shouldThrow<WrongCodeException> { manage.confirm(id, "000000", "10.0.0.1") }
        manage.status(id).enabled shouldBe false

        // when
        val codes = manage.confirm(id, appCode(), "10.0.0.1")

        // then
        codes.codes shouldHaveSize 10
        manage.status(id) shouldBe SecondFactorStatusResult(clock.instant(), recoveryCodesLeft = 10)
        shouldThrow<SecondFactorAlreadyOnException> { manage.start(id, "robin") }
    }

    @Test
    @Tag("CORE-AUTH-4")
    fun `confirming without starting is refused`() {
        shouldThrow<NoSecondFactorSetupException> { manage.confirm(id, "123456", "10.0.0.1") }
    }

    @Test
    @Tag("CORE-AUTH-5")
    fun `with the second factor on, the password alone does not sign in`() {
        // given
        turnOn()

        // when
        val result = signIn.execute(signInCommand())

        // then
        result.shouldBeInstanceOf<SignInResult.SecondFactorRequired>()
        sessions.sessions.values shouldHaveSize 0
        pendingSignIns.rows.values
            .single()
            .userId shouldBe id
    }

    @Test
    @Tag("CORE-AUTH-5")
    fun `a right code after the password signs in, and the same code does not work twice`() {
        // given
        turnOn()
        clock.now = clock.now.plus(Duration.ofMinutes(1))
        val code = appCode()
        val first = signIn.execute(signInCommand()) as SignInResult.SecondFactorRequired

        // when
        val signedIn = completeSignIn.execute(complete(first.token, code))

        // then
        signedIn.user shouldBe robin
        sessions.sessions.values shouldHaveSize 1
        pendingSignIns.rows.values shouldHaveSize 0

        // and when the same code is tried again within its 30 seconds
        val second = signIn.execute(signInCommand()) as SignInResult.SecondFactorRequired
        shouldThrow<WrongSignInCodeException> { completeSignIn.execute(complete(second.token, code)) }.code shouldBe
            "auth.wrong-code"
    }

    @Test
    @Tag("CORE-AUTH-5")
    fun `the code step ends after 5 minutes and cannot be used without the password step`() {
        // given
        turnOn()
        val pending = signIn.execute(signInCommand()) as SignInResult.SecondFactorRequired
        clock.now = clock.now.plus(Duration.ofMinutes(5))

        // then
        shouldThrow<SignInExpiredException> { completeSignIn.execute(complete(pending.token, appCode())) }
        shouldThrow<SignInExpiredException> { completeSignIn.execute(complete(SessionToken.generate(), appCode())) }
        shouldThrow<SignInExpiredException> {
            completeSignIn.execute(complete(pending.token, appCode()).copy(pendingToken = null))
        }
    }

    @Test
    @Tag("CORE-AUTH-2")
    fun `wrong codes are slowed down like wrong passwords`() {
        // given
        turnOn()
        val pending = signIn.execute(signInCommand()) as SignInResult.SecondFactorRequired
        repeat(
            5,
        ) { shouldThrow<WrongSignInCodeException> { completeSignIn.execute(complete(pending.token, "000000")) } }

        // then
        shouldThrow<TooManySignInAttemptsException> { completeSignIn.execute(complete(pending.token, appCode())) }
        clock.now = clock.now.plusSeconds(30)
        completeSignIn.execute(complete(pending.token, appCode())).user shouldBe robin
    }

    @Test
    @Tag("CORE-AUTH-6")
    fun `a recovery code signs in once and is then used up`() {
        // given
        val codes = turnOn()
        val pending = signIn.execute(signInCommand()) as SignInResult.SecondFactorRequired

        // when
        completeSignIn.execute(complete(pending.token, codes[0].uppercase(), CompleteSignInCommand.Method.RECOVERY))

        // then
        manage.status(id).recoveryCodesLeft shouldBe 9
        val again = signIn.execute(signInCommand()) as SignInResult.SecondFactorRequired
        shouldThrow<WrongSignInCodeException> {
            completeSignIn.execute(complete(again.token, codes[0], CompleteSignInCommand.Method.RECOVERY))
        }
    }

    @Test
    @Tag("CORE-AUTH-6")
    fun `new recovery codes need the password and make the old ones stop working`() {
        // given
        val old = turnOn()

        // then
        shouldThrow<WrongPasswordException> { manage.createRecoveryCodes(id, "wrong", "10.0.0.1") }
        val new = manage.createRecoveryCodes(id, "secret", "10.0.0.1").codes
        new shouldHaveSize 10
        verify.useRecoveryCode(id, old[0]) shouldBe false
        verify.useRecoveryCode(id, new[0]) shouldBe true
    }

    @Test
    @Tag("CORE-AUTH-4")
    fun `turning off needs the password and a code, and ends the recovery codes`() {
        // given
        val codes = turnOn()
        clock.now = clock.now.plus(Duration.ofMinutes(1))

        // then
        shouldThrow<WrongPasswordException> { manage.turnOff(turnOff("wrong", appCode = appCode())) }
        shouldThrow<WrongCodeException> { manage.turnOff(turnOff("secret", appCode = "000000")) }
        shouldThrow<WrongCodeException> { manage.turnOff(turnOff("secret")) }
        manage.status(id).enabled shouldBe true

        // when
        manage.turnOff(turnOff("secret", recoveryCode = codes[1]))

        // then
        manage.status(id) shouldBe SecondFactorStatusResult(null, 0)
        recoveryCodes.codes.size shouldBe 0
        signIn.execute(signInCommand()).shouldBeInstanceOf<SignInResult.SignedIn>()
        shouldThrow<SecondFactorOffException> { manage.turnOff(turnOff("secret", appCode = appCode())) }
        shouldThrow<SecondFactorOffException> { manage.createRecoveryCodes(id, "secret", "10.0.0.1") }
    }

    @Test
    @Tag("CORE-AUTH-4")
    fun `turning off works with a code from the app too`() {
        turnOn()
        clock.now = clock.now.plus(Duration.ofMinutes(1))

        manage.turnOff(turnOff("secret", appCode = appCode()))

        manage.status(id).enabled shouldBe false
    }

    @Test
    @Tag("CORE-AUTH-5")
    fun `an unreadable app secret is a server fault, not a wrong code, and recovery codes still work`() {
        // given: the server's secret key changed after the second factor was turned on
        val codes = turnOn()
        cipher.keyLost = true
        val pending = signIn.execute(signInCommand()) as SignInResult.SecondFactorRequired

        // when
        val fault =
            shouldThrow<SecondFactorUnreadableException> { completeSignIn.execute(complete(pending.token, appCode())) }

        // then
        fault.code shouldBe "auth.second-factor-unreadable"
        failedSignIns.rows shouldBe emptyMap()
        completeSignIn
            .execute(complete(pending.token, codes[0], CompleteSignInCommand.Method.RECOVERY))
            .user shouldBe robin
    }

    @Test
    @Tag("CORE-AUTH-4")
    fun `confirming a new app secret the server key cannot read is a server fault, and starting again helps`() {
        // given
        manage.start(id, "robin")
        cipher.keyLost = true

        // then
        shouldThrow<SecondFactorUnreadableException> { manage.confirm(id, appCode(), "10.0.0.1") }
        failedSignIns.rows shouldBe emptyMap()
        cipher.keyLost = false
        manage.start(id, "robin")
        manage.confirm(id, appCode(), "10.0.0.1").codes shouldHaveSize 10
    }

    /** Turns robin's second factor on and returns the recovery codes. */
    private fun turnOn(): List<String> {
        manage.start(id, "robin")
        return manage.confirm(id, appCode(), "10.0.0.1").codes.also {
            it.forEach { code -> RecoveryCode.parse(code) shouldNotBe null }
        }
    }

    private fun appCode(): String = Totp.code(secret.bytes, Totp.stepAt(clock.instant()))

    private fun signInCommand() = SignInCommand("robin", "secret", false, "10.0.0.1", "Firefox")

    private fun complete(
        token: SessionToken,
        code: String,
        method: CompleteSignInCommand.Method = CompleteSignInCommand.Method.APP,
    ) = CompleteSignInCommand(token.value, code, method, false, "10.0.0.1", "Firefox")

    private fun turnOff(
        password: String,
        appCode: String? = null,
        recoveryCode: String? = null,
    ) = TurnOffSecondFactorCommand(id, password, appCode, recoveryCode, "10.0.0.1")
}
