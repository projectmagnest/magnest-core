package io.projectmagnest.core.auth.application.usecase

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.projectmagnest.core.auth.domain.HttpsRequiredException
import io.projectmagnest.core.auth.domain.LoginKey
import io.projectmagnest.core.auth.domain.PendingSignIn
import io.projectmagnest.core.auth.domain.SecondFactor
import io.projectmagnest.core.auth.domain.SessionToken
import io.projectmagnest.core.auth.domain.WebSession
import io.projectmagnest.core.common.throttle.FailedAttempts
import io.projectmagnest.core.users.api.AccountNoticeKind
import io.projectmagnest.core.users.api.Role
import io.projectmagnest.core.users.api.UserId
import io.projectmagnest.core.users.api.UserSummary
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import java.time.Instant
import java.util.UUID

class AccountRecoveryUseCasesTest {
    private val now = Instant.parse("2026-12-20T10:00:00Z")
    private val sessions = InMemoryWebSessionRepository()
    private val pendingSignIns = InMemoryPendingSignInRepository()
    private val failedSignIns = InMemoryFailedSignInStore()
    private val secondFactors = InMemorySecondFactorRepository()
    private val recoveryCodes = InMemoryRecoveryCodeRepository()
    private val recovery = FakeAccountRecoveryFacade()
    private val tokens = InMemoryAccessTokenRepository()
    private val signOut = signOutEverywhere(sessions, pendingSignIns, tokens)
    private var httpsRequired = false
    private val reset =
        ResetPasswordWithLinkUseCase(
            recovery,
            { httpsRequired },
            signOut,
            failedSignIns,
            secondFactors,
        )
    private val turnOff = TurnOffSecondFactorForUserUseCase(secondFactors, recoveryCodes, recovery, signOut)
    private val robin = UserSummary(UserId(UUID.randomUUID()), "robin", "Robin", setOf(Role.ADMIN, Role.MEMBER))
    private val id = robin.id.value

    @Test
    @Tag("CORE-AUTH-10")
    fun `a new password from a reset link signs the user out everywhere and keeps the second factor`() {
        // given
        recovery.addLink("token", robin)
        val kim = UUID.randomUUID()
        session(id)
        session(id)
        val kimsSession = session(kim)
        pendingSignIns.insert(
            PendingSignIn(UUID.randomUUID(), id, SessionToken.generate().hash(), now, now + PendingSignIn.LIFETIME),
        )
        secondFactors.save(SecondFactor(id, byteArrayOf(1), now, null, now))

        // when
        reset.check("token", secureConnection = false) shouldBe
            ResetLinkCheckResult("robin", secondFactorEnabled = true)
        reset.execute(ResetPasswordWithLinkCommand("token", "new", secureConnection = false))

        // then
        recovery.newPasswords[robin.id] shouldBe "new"
        sessions.sessions.keys shouldBe setOf(kimsSession)
        pendingSignIns.rows.values
            .filter { it.userId == id }
            .shouldBeEmpty()
        secondFactors.rows[id]?.enabled shouldBe true
    }

    @Test
    @Tag("CORE-AUTH-12")
    fun `a reset forgets the wrong passwords of the account from every address`() {
        // given
        recovery.addLink("token", robin)
        val blocked = FailedAttempts.NONE.afterFailure(now)
        failedSignIns.save(LoginKey.forAccount(id), "10.0.0.1", blocked, now)
        failedSignIns.save(LoginKey.forAccount(id), "10.0.0.2", blocked, now)
        val otherAccount = LoginKey.forAccount(UUID.randomUUID())
        failedSignIns.save(otherAccount, "10.0.0.1", blocked, now)

        // when
        reset.execute(ResetPasswordWithLinkCommand("token", "new", secureConnection = false))

        // then
        failedSignIns.rows.keys.map { it.first } shouldBe listOf(otherAccount)
    }

    @Test
    @Tag("CORE-AUTH-10")
    fun `a public server takes reset links only over HTTPS`() {
        // given
        recovery.addLink("token", robin)
        httpsRequired = true

        // then
        shouldThrow<HttpsRequiredException> { reset.check("token", secureConnection = false) }
        shouldThrow<HttpsRequiredException> {
            reset.execute(ResetPasswordWithLinkCommand("token", "new", secureConnection = false))
        }
        reset.check("token", secureConnection = true).username shouldBe "robin"
    }

    @Test
    @Tag("CORE-AUTH-12")
    fun `turning the second factor off for a user removes it and the recovery codes and tells the user`() {
        // given
        secondFactors.save(SecondFactor(id, byteArrayOf(1), now, null, now))
        recoveryCodes.replaceAll(id, listOf(SessionToken.generate().hash()))

        // when
        val wasOn = turnOff.execute(robin.id)

        // then
        wasOn shouldBe true
        secondFactors.rows[id] shouldBe null
        recoveryCodes.countUnused(id) shouldBe 0
        recovery.openNotices(robin.id).map { it.kind } shouldBe listOf(AccountNoticeKind.SECOND_FACTOR_OFF)
    }

    @Test
    @Tag("CORE-AUTH-12")
    fun `when it was off there is nothing to tell`() {
        secondFactors.save(SecondFactor(id, byteArrayOf(1), enabledAt = null, lastUsedStep = null, createdAt = now))

        turnOff.execute(robin.id) shouldBe false

        secondFactors.rows[id] shouldBe null
        recovery.openNotices(robin.id).shouldBeEmpty()
    }

    @Test
    @Tag("CORE-AUTH-10")
    fun `notices are read and marked through the users context`() {
        // given
        val notices = SeeAccountNoticesUseCase(recovery)
        recovery.addNotice(robin.id, AccountNoticeKind.PASSWORD_RESET)
        val notice = notices.open(robin.id).single()

        // when
        notices.markSeen(UserId(UUID.randomUUID()), notice.id)
        notices.open(robin.id) shouldBe listOf(notice)
        notices.markSeen(robin.id, notice.id)

        // then
        notices.open(robin.id).shouldBeEmpty()
    }

    private fun session(userId: UUID): UUID {
        val session = WebSession(UUID.randomUUID(), userId, SessionToken.generate().hash(), null, now, now)
        sessions.insert(session)
        return session.id
    }
}
