package io.projectmagnest.core.users.application.usecase

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldStartWith
import io.projectmagnest.core.common.paging.PageRequest
import io.projectmagnest.core.users.api.NewAccount
import io.projectmagnest.core.users.api.Role
import io.projectmagnest.core.users.api.UserId
import io.projectmagnest.core.users.domain.AccountTakenException
import io.projectmagnest.core.users.domain.AdminRequiredException
import io.projectmagnest.core.users.domain.DisplayName
import io.projectmagnest.core.users.domain.EmailAddress
import io.projectmagnest.core.users.domain.InvalidAccountDetailsException
import io.projectmagnest.core.users.domain.InvitationInvalidException
import io.projectmagnest.core.users.domain.InvitationNotFoundException
import io.projectmagnest.core.users.domain.User
import io.projectmagnest.core.users.domain.Username
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import java.time.Duration
import java.time.Instant
import java.util.UUID

class InvitationsUseCaseTest {
    private val clock = MutableClock(Instant.parse("2026-12-20T10:00:00Z"))
    private val users = InMemoryUserRepository()
    private val invitations = InMemoryInvitationRepository(users)
    private val useCase = InvitationsUseCase(invitations, users, FakePasswordHasher(), clock)
    private val alex = user("alex", setOf(Role.ADMIN, Role.MEMBER), email = "alex@example.com")

    private fun user(
        username: String,
        roles: Set<Role>,
        email: String? = null,
    ): User =
        User(
            UserId(UUID.randomUUID()),
            Username.of(username),
            DisplayName.of(username.replaceFirstChar(Char::uppercase)),
            EmailAddress.ofOptional(email),
            roles,
            clock.instant(),
        ).also { users.insert(it, "hash") }

    private fun tokenOf(path: String) = path.removePrefix("/join/")

    private fun account(
        username: String = "mark",
        email: String? = null,
        password: String = "secret",
    ) = NewAccount(username, "Mark Lysenko", password, email)

    @Test
    @Tag("CORE-USER-1")
    fun `an admin gets a join link that expires after 7 days`() {
        val created = useCase.create(alex.id)

        created.path shouldStartWith "/join/"
        tokenOf(created.path).length shouldBe 43
        created.expiresAt shouldBe clock.instant() + Duration.ofDays(7)
        useCase.check(tokenOf(created.path)) shouldBe alex
    }

    @Test
    @Tag("CORE-USER-1")
    fun `only an active admin can invite`() {
        val member = user("mark", setOf(Role.MEMBER))

        shouldThrow<AdminRequiredException> { useCase.create(member.id) }
        users.disabled += alex.id
        shouldThrow<AdminRequiredException> { useCase.create(alex.id) }
    }

    @Test
    @Tag("CORE-USER-2")
    fun `joining makes a Member and uses the link up`() {
        val token = tokenOf(useCase.create(alex.id).path)

        val mark = useCase.join(token, account(email = "mark@example.com"))

        mark.roles shouldBe setOf(Role.MEMBER)
        mark.username.value shouldBe "mark"
        mark.email?.value shouldBe "mark@example.com"
        users.passwordHashOf(mark.id) shouldBe "hash(secret)"
        shouldThrow<InvitationInvalidException> { useCase.join(token, account(username = "other")) }
        shouldThrow<InvitationInvalidException> { useCase.check(token) }
    }

    @Test
    @Tag("CORE-USER-1")
    fun `a link stops working after 7 days`() {
        val token = tokenOf(useCase.create(alex.id).path)

        clock.now += Duration.ofDays(7)

        shouldThrow<InvitationInvalidException> { useCase.check(token) }
        shouldThrow<InvitationInvalidException> { useCase.join(token, account()) }
    }

    @Test
    @Tag("CORE-USER-1")
    fun `a link stops working when its admin is disabled or no longer an admin`() {
        val olena = user("olena", setOf(Role.ADMIN, Role.MEMBER))
        val fromAlex = tokenOf(useCase.create(alex.id).path)
        val fromOlena = tokenOf(useCase.create(olena.id).path)

        users.disabled += alex.id
        val index = users.users.indexOfFirst { it.first.id == olena.id }
        users.users[index] = users.users[index].first.copy(roles = setOf(Role.MEMBER)) to "hash"

        shouldThrow<InvitationInvalidException> { useCase.join(fromAlex, account()) }
        shouldThrow<InvitationInvalidException> { useCase.join(fromOlena, account()) }
    }

    @Test
    @Tag("CORE-USER-2")
    fun `a taken username or email address is refused, also both at once, and the link stays usable`() {
        val token = tokenOf(useCase.create(alex.id).path)

        shouldThrow<AccountTakenException> { useCase.join(token, account(username = "ALEX")) }.code shouldBe
            "users.username-taken"
        shouldThrow<AccountTakenException> { useCase.join(token, account(email = "Alex@Example.com")) }.code shouldBe
            "users.email-taken"
        shouldThrow<AccountTakenException> {
            useCase.join(token, account(username = "alex", email = "alex@example.com"))
        }.code shouldBe "users.username-and-email-taken"

        useCase.join(token, account()).username.value shouldBe "mark"
    }

    @Test
    @Tag("CORE-USER-2")
    fun `an invalid field is refused before anything is used, a username with @ included`() {
        val token = tokenOf(useCase.create(alex.id).path)

        shouldThrow<InvalidAccountDetailsException> {
            useCase.join(
                token,
                account(username = "mark@home"),
            )
        }.code shouldBe
            "users.username-invalid"
        shouldThrow<InvalidAccountDetailsException> { useCase.join(token, account(password = "")) }.code shouldBe
            "users.password-invalid"

        useCase.check(token) shouldBe alex
    }

    @Test
    @Tag("CORE-USER-2")
    fun `a link that is no token at all is invalid without a lookup`() {
        shouldThrow<InvitationInvalidException> { useCase.check("nonsense") }
        shouldThrow<InvitationInvalidException> { useCase.join("", account()) }
    }

    @Test
    @Tag("CORE-USER-3")
    fun `open invitations are listed newest first and a cancelled one stops working at once`() {
        val first = tokenOf(useCase.create(alex.id).path)
        clock.now += Duration.ofMinutes(1)
        useCase.create(alex.id)

        val listed = useCase.listOpen(PageRequest.first()).items
        listed.map { it.createdAt } shouldBe listOf(clock.instant(), clock.instant() - Duration.ofMinutes(1))
        listed.map { it.createdByName }.toSet() shouldBe setOf("Alex")

        useCase.cancel(listed.last().id)

        shouldThrow<InvitationInvalidException> { useCase.check(first) }
        useCase.listOpen(PageRequest.first()).items.size shouldBe 1
        shouldThrow<InvitationNotFoundException> { useCase.cancel(listed.last().id) }
        shouldThrow<InvitationNotFoundException> { useCase.cancel(UUID.randomUUID()) }
    }

    @Test
    @Tag("CORE-USER-3")
    fun `used and expired invitations leave the list`() {
        useCase.join(tokenOf(useCase.create(alex.id).path), account())
        useCase.create(alex.id)
        clock.now += Duration.ofDays(8)

        useCase.listOpen(PageRequest.first()).items.shouldBeEmpty()
    }
}
