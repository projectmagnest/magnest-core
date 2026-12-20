package io.projectmagnest.core.users.application.usecase

import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.projectmagnest.core.users.api.NewAccount
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

@Tag("CORE-AUTH-1")
class CheckPasswordUseCaseTest {
    private val repository = InMemoryUserRepository()
    private val hasher = FakePasswordHasher()
    private val useCase = CheckPasswordUseCase(repository, hasher)
    private val robin =
        CreateFirstAdminUseCase(repository, hasher, Clock.fixed(Instant.parse("2026-12-20T10:00:00Z"), ZoneOffset.UTC))
            .execute(NewAccount("Robin", "Robin", "secret", "Robin@Example.com"))

    @Test
    fun `the username works in any case`() {
        useCase.execute(CheckPasswordQuery("rOBIN", "secret")) shouldBe robin
    }

    @Test
    fun `the email address works in the same field, in any case`() {
        useCase.execute(CheckPasswordQuery(" robin@EXAMPLE.com ", "secret")) shouldBe robin
    }

    @Test
    fun `a wrong password is refused`() {
        useCase.execute(CheckPasswordQuery("robin", "Secret")).shouldBeNull()
    }

    @Test
    fun `an unknown login is refused after the same amount of hashing work`() {
        // when
        val result = useCase.execute(CheckPasswordQuery("nobody", "secret"))

        // then
        result.shouldBeNull()
        hasher.checks shouldBe 1
    }

    @Test
    fun `a disabled account cannot sign in, even with the right password`() {
        // given
        repository.disabled += robin.id

        // then
        useCase.execute(CheckPasswordQuery("robin", "secret")).shouldBeNull()
        hasher.checks shouldBe 1
    }

    @Test
    fun `a very long password is refused without hashing all of it`() {
        useCase.execute(CheckPasswordQuery("robin", "x".repeat(5000))).shouldBeNull()
        hasher.checks shouldBe 1
    }

    @Test
    fun `finds the account id by username or email, also when disabled`() {
        repository.disabled += robin.id

        useCase.findAccountId("ROBIN") shouldBe robin.id
        useCase.findAccountId("robin@example.com") shouldBe robin.id
        useCase.findAccountId("nobody").shouldBeNull()
    }
}
