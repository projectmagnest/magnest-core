package io.projectmagnest.core.users.application.usecase

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.projectmagnest.core.common.paging.PageRequest
import io.projectmagnest.core.users.api.Role
import io.projectmagnest.core.users.api.UserDisabled
import io.projectmagnest.core.users.api.UserEnabled
import io.projectmagnest.core.users.api.UserEvent
import io.projectmagnest.core.users.api.UserId
import io.projectmagnest.core.users.domain.AdminRequiredException
import io.projectmagnest.core.users.domain.LastAdminException
import io.projectmagnest.core.users.domain.NotYourselfException
import io.projectmagnest.core.users.domain.SearchInvalidException
import io.projectmagnest.core.users.domain.UserDisabledException
import io.projectmagnest.core.users.domain.UserListing
import io.projectmagnest.core.users.domain.UserNotFoundException
import io.projectmagnest.core.users.domain.UserStatus
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import java.time.Instant
import java.util.UUID

class UserAdministrationUseCaseTest {
    private val clock = MutableClock(Instant.parse("2026-12-20T10:00:00Z"))
    private val users = InMemoryUserAdministration()
    private val invitations = InMemoryInvitationRepository(InMemoryUserRepository())
    private val events = mutableListOf<UserEvent>()
    private val storage = mutableMapOf<UserId, Long>()
    private val secondFactors = mutableMapOf<UserId, Instant>()
    private val access = FakeAccountAccess(secondFactors)
    private val useCase =
        UserAdministrationUseCase(users, invitations, events::add, { storage }, access, clock)
    private val alex = users.add("alex", admin = true)
    private val mark = users.add("mark")

    @Test
    @Tag("CORE-USER-4")
    fun `the list shows storage per user, 0 for users without any, and refuses a too long search`() {
        storage[alex] = 12_400_000_000

        val page = useCase.list(UserListing.CURRENT, " ", PageRequest.first())

        page.items.map { it.user.username to it.storageBytes } shouldContainExactly
            listOf("alex" to 12_400_000_000, "mark" to 0L)
        users.lastSearch shouldBe null
        useCase.list(UserListing.CURRENT, " ma ", PageRequest.first())
        users.lastSearch?.text shouldBe "ma"
        shouldThrow<SearchInvalidException> { useCase.list(UserListing.CURRENT, "x".repeat(101), PageRequest.first()) }
    }

    @Test
    @Tag("CORE-USER-8")
    fun `the list shows since when a second factor is on`() {
        secondFactors[mark] = clock.now.minusSeconds(3600)

        useCase
            .list(
                UserListing.CURRENT,
                null,
                PageRequest.first(),
            ).items
            .map { it.secondFactorSince } shouldContainExactly
            listOf(null, clock.now.minusSeconds(3600))
        useCase.get(mark).secondFactorSince shouldBe clock.now.minusSeconds(3600)
    }

    @Test
    @Tag("CORE-USER-5")
    fun `an admin makes someone an admin and takes the role away again, which cancels their invitations`() {
        useCase.grantAdmin(alex, mark).user.roles shouldBe setOf(Role.ADMIN, Role.MEMBER)
        useCase.grantAdmin(alex, mark).user.roles shouldBe setOf(Role.ADMIN, Role.MEMBER)

        useCase.revokeAdmin(alex, mark).user.roles shouldBe setOf(Role.MEMBER)

        invitations.cancelledFor shouldContainExactly listOf(mark)
        users.locks shouldBe 3
    }

    @Test
    @Tag("CORE-USER-9")
    fun `a disabled user cannot become an admin`() {
        useCase.disable(alex, mark)

        shouldThrow<UserDisabledException> { useCase.grantAdmin(alex, mark) }
    }

    @Test
    @Tag("CORE-USER-6")
    fun `the last active admin keeps the role, also when removing it from themselves`() {
        shouldThrow<LastAdminException> { useCase.revokeAdmin(alex, alex) }

        useCase.grantAdmin(alex, mark)
        useCase.revokeAdmin(alex, alex).user.roles shouldBe setOf(Role.MEMBER)
        // alex is no admin any more: the next change is refused
        shouldThrow<AdminRequiredException> { useCase.grantAdmin(alex, alex) }
    }

    @Test
    @Tag("CORE-USER-6")
    fun `a disabled admin does not count as an active admin`() {
        useCase.grantAdmin(alex, mark)
        useCase.disable(alex, mark)

        shouldThrow<LastAdminException> { useCase.revokeAdmin(alex, alex) }
        users.find(mark)?.roles shouldBe setOf(Role.ADMIN, Role.MEMBER)
    }

    @Test
    @Tag("CORE-USER-9")
    fun `disabling signs out through an event, keeps the roles, and enabling brings the account back as before`() {
        useCase.grantAdmin(alex, mark)

        val disabled = useCase.disable(alex, mark)
        useCase.disable(alex, mark)

        disabled.user.status shouldBe UserStatus.DISABLED
        disabled.user.roles shouldBe setOf(Role.ADMIN, Role.MEMBER)
        events shouldContainExactly listOf(UserDisabled(mark))
        invitations.cancelledFor shouldContainExactly listOf(mark)

        useCase.enable(alex, mark).user.status shouldBe UserStatus.ACTIVE
        events shouldContainExactly listOf(UserDisabled(mark), UserEnabled(mark))
    }

    @Test
    @Tag("CORE-USER-9")
    fun `nobody disables their own account, and unknown or deleted users are not found`() {
        shouldThrow<NotYourselfException> { useCase.disable(alex, alex) }
        shouldThrow<UserNotFoundException> { useCase.disable(alex, UserId(UUID.randomUUID())) }
        users.setStatus(mark, UserStatus.DELETED)
        shouldThrow<UserNotFoundException> { useCase.enable(alex, mark) }
        events.shouldBeEmpty()
    }

    @Test
    @Tag("CORE-USER-4")
    fun `last use only moves forward`() {
        useCase.recordUse(mark, clock.now)
        useCase.recordUse(mark, clock.now.minusSeconds(60))

        users.find(mark)?.lastUsedAt shouldBe clock.now
    }
}
