package io.projectmagnest.core.users.application.usecase

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.projectmagnest.core.users.api.NewAccount
import io.projectmagnest.core.users.domain.InvalidAccountDetailsException
import io.projectmagnest.core.users.domain.UserNotFoundException
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

@Tag("CORE-AUTH-9")
class SetPasswordUseCaseTest {
    private val repository = InMemoryUserRepository()
    private val hasher = FakePasswordHasher()
    private val checkPassword = CheckPasswordUseCase(repository, hasher)
    private val useCase = SetPasswordUseCase(repository, hasher)
    private val robin =
        CreateFirstAdminUseCase(repository, hasher, Clock.fixed(Instant.parse("2026-12-20T10:00:00Z"), ZoneOffset.UTC))
            .execute(NewAccount("robin", "Robin", "old", null))

    @Test
    fun `any new password that is not empty works, the old one stops working`() {
        useCase.execute(robin.id, "x")

        checkPassword.verify(robin.id, "x") shouldBe true
        checkPassword.verify(robin.id, "old") shouldBe false
    }

    @Test
    fun `an empty new password is refused`() {
        shouldThrow<InvalidAccountDetailsException> { useCase.execute(robin.id, "") }.code shouldBe
            "users.password-invalid"
        checkPassword.verify(robin.id, "old") shouldBe true
    }

    @Test
    fun `a disabled user cannot change the password`() {
        repository.disabled += robin.id

        shouldThrow<UserNotFoundException> { useCase.execute(robin.id, "new") }
        checkPassword.verify(robin.id, "old") shouldBe false
    }
}
