package io.projectmagnest.core.users.application.usecase

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.projectmagnest.core.users.api.ResetLink
import io.projectmagnest.core.users.api.UserId
import io.projectmagnest.core.users.domain.SecondFactorOffException
import io.projectmagnest.core.users.domain.UserDisabledException
import io.projectmagnest.core.users.domain.UserNotFoundException
import io.projectmagnest.core.users.domain.UserStatus
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import java.time.Instant

class SignInHelpUseCaseTest {
    private val clock = MutableClock(Instant.parse("2026-12-20T10:00:00Z"))
    private val users = InMemoryUserAdministration()
    private val created = mutableListOf<Pair<UserId, UserId?>>()
    private val resetLinks =
        object : ResetLinksUseCase(
            InMemoryUserRepository(),
            InMemoryOneTimeLinkRepository(),
            InMemoryAccountNoticeRepository(),
            FakePasswordHasher(),
            clock,
        ) {
            override fun create(
                userId: UserId,
                createdBy: UserId?,
            ): ResetLink {
                created += userId to createdBy
                return ResetLink("t".repeat(43), clock.now)
            }
        }
    private val secondFactors = mutableMapOf<UserId, Instant>()
    private val useCase = SignInHelpUseCase(users, resetLinks, FakeAccountAccess(secondFactors))
    private val alex = users.add("alex", admin = true)
    private val mark = users.add("mark")

    @Test
    @Tag("CORE-USER-7")
    fun `an admin makes a reset link for an active user, as the admin who made it`() {
        useCase.createResetLink(alex, mark).path shouldBe "/reset-password/" + "t".repeat(43)

        created shouldContainExactly listOf(mark to alex)
        users.locks shouldBe 1
    }

    @Test
    @Tag("CORE-USER-7")
    fun `no reset link for a disabled or deleted user`() {
        users.setStatus(mark, UserStatus.DISABLED)
        shouldThrow<UserDisabledException> { useCase.createResetLink(alex, mark) }
        users.setStatus(mark, UserStatus.DELETED)
        shouldThrow<UserNotFoundException> { useCase.createResetLink(alex, mark) }
        created shouldBe emptyList()
    }

    @Test
    @Tag("CORE-USER-8")
    fun `an admin turns a second factor off once, the second time it is off already`() {
        secondFactors[mark] = clock.now

        useCase.turnOffSecondFactor(alex, mark)

        secondFactors shouldBe emptyMap()
        shouldThrow<SecondFactorOffException> { useCase.turnOffSecondFactor(alex, mark) }
    }
}
