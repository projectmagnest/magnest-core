package io.projectmagnest.core.users.application.usecase

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.projectmagnest.core.users.api.NewAccount
import io.projectmagnest.core.users.api.Role
import io.projectmagnest.core.users.api.UserId
import io.projectmagnest.core.users.application.port.UserRepository
import io.projectmagnest.core.users.domain.AdminExistsException
import io.projectmagnest.core.users.domain.InvalidAccountDetailsException
import io.projectmagnest.core.users.domain.User
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID

@Tag("CORE-START-3")
class CreateFirstAdminUseCaseTest {
    private val now = Instant.parse("2026-12-19T10:00:00Z")
    private val id = UUID.fromString("00000000-0000-0000-0000-000000000007")
    private val repository = InMemoryUserRepository()
    private val useCase =
        CreateFirstAdminUseCase(repository, { "hash(${it.value})" }, Clock.fixed(now, ZoneOffset.UTC)) { id }

    @Test
    fun `creates an admin who is also a member, with a hashed password`() {
        // when
        val user = useCase.execute(NewAccount(" robin ", "Robin", "secret", "robin@example.com"))

        // then
        user.id shouldBe UserId(id)
        user.username.value shouldBe "robin"
        user.roles shouldBe setOf(Role.ADMIN, Role.MEMBER)
        user.createdAt shouldBe now
        repository.users shouldBe listOf(user to "hash(secret)")
    }

    @Test
    fun `the email address is optional`() {
        useCase.execute(NewAccount("robin", "Robin", "secret", null)).email shouldBe null
    }

    @Test
    fun `refuses when an admin exists already`() {
        // given
        useCase.execute(NewAccount("robin", "Robin", "secret", null))

        // when / then
        shouldThrow<AdminExistsException> { useCase.execute(NewAccount("other", "Other", "secret", null)) }
            .code shouldBe "users.admin-exists"
    }

    @Test
    fun `saves nothing when the input is invalid`() {
        shouldThrow<InvalidAccountDetailsException> { useCase.execute(NewAccount("ro@bin", "Robin", "secret", null)) }

        repository.users.shouldBeEmpty()
    }

    private class InMemoryUserRepository : UserRepository {
        val users = mutableListOf<Pair<User, String>>()

        override fun anyAdminExists(): Boolean = users.any { Role.ADMIN in it.first.roles }

        override fun insert(
            user: User,
            passwordHash: String,
        ) {
            users += user to passwordHash
        }

        override fun findActive(id: UserId): User? = users.firstOrNull { it.first.id == id }?.first
    }
}
