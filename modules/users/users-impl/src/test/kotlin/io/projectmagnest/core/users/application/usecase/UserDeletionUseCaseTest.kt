package io.projectmagnest.core.users.application.usecase

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.projectmagnest.core.users.api.UserDeleted
import io.projectmagnest.core.users.api.UserEvent
import io.projectmagnest.core.users.api.UserId
import io.projectmagnest.core.users.api.UserPurged
import io.projectmagnest.core.users.api.UserRestored
import io.projectmagnest.core.users.domain.AdminRequiredException
import io.projectmagnest.core.users.domain.ConfirmationMismatchException
import io.projectmagnest.core.users.domain.Deletion
import io.projectmagnest.core.users.domain.LinkToken
import io.projectmagnest.core.users.domain.NotYourselfException
import io.projectmagnest.core.users.domain.OneTimeLink
import io.projectmagnest.core.users.domain.UserNotFoundException
import io.projectmagnest.core.users.domain.UserStatus
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import java.time.Duration
import java.time.Instant
import java.util.UUID

@Tag("CORE-USER-10")
class UserDeletionUseCaseTest {
    private val clock = MutableClock(Instant.parse("2026-12-20T10:00:00Z"))
    private val users = InMemoryUserAdministration()
    private val deletions = InMemoryUserDeletions(users)
    private val invitations = InMemoryInvitationRepository(InMemoryUserRepository())
    private val links = InMemoryOneTimeLinkRepository()
    private val events = mutableListOf<UserEvent>()
    private val useCase = UserDeletionUseCase(users, deletions, invitations, links, events::add, clock)
    private val alex = users.add("alex", admin = true)
    private val mark = users.add("mark")

    @Test
    fun `deleting needs the username typed, signs out through an event and cancels links and invitations`() {
        val token = LinkToken.generate()
        links.insert(OneTimeLink.reset(token, mark, alex, clock.now))

        shouldThrow<ConfirmationMismatchException> { useCase.delete(alex, mark, "marc") }
        useCase.delete(alex, mark, "  MARK ")

        val deleted = users.find(mark)!!
        deleted.status shouldBe UserStatus.DELETED
        deleted.deletion shouldBe Deletion(clock.now, alex, "alex")
        deleted.deletion!!.removedAt shouldBe clock.now + Duration.ofDays(30)
        events shouldContainExactly listOf(UserDeleted(mark))
        invitations.cancelledFor shouldContainExactly listOf(mark)
        links.findOpenResetLinkUser(token.hash(), clock.now).shouldBeNull()
        // deleting again: the account is gone for the actions
        shouldThrow<UserNotFoundException> { useCase.delete(alex, mark, "mark") }
    }

    @Test
    @Tag("CORE-USER-6")
    fun `nobody deletes themselves, and a disabled admin may not delete anyone`() {
        // Only another active admin can delete an admin, so an active admin always stays (CORE-USER-6); the use case
        // still counts under the lock as a safeguard.
        shouldThrow<NotYourselfException> { useCase.delete(alex, alex, "alex") }
        val olena = users.add("olena", admin = true)
        users.setStatus(olena, UserStatus.DISABLED)

        shouldThrow<AdminRequiredException> { useCase.delete(olena, alex, "alex") }
        events.shouldBeEmpty()
    }

    @Test
    fun `restoring within 30 days brings the account back as it was, disabled or not`() {
        users.setStatus(mark, UserStatus.DISABLED)
        useCase.delete(alex, mark, "mark")
        clock.now = clock.now + Duration.ofDays(30) - Duration.ofSeconds(1)

        useCase.restore(alex, mark)
        useCase.restore(alex, mark)

        users.find(mark)!!.status shouldBe UserStatus.DISABLED
        users.find(mark)!!.deletion.shouldBeNull()
        events shouldContainExactly listOf(UserDeleted(mark), UserRestored(mark))
    }

    @Test
    fun `after 30 days the account cannot be restored and the clean-up removes it for good`() {
        useCase.delete(alex, mark, "mark")
        clock.now = clock.now + Duration.ofDays(30)
        useCase.dueForRemoval().shouldBeEmpty()
        clock.now = clock.now + Duration.ofSeconds(1)

        shouldThrow<UserNotFoundException> { useCase.restore(alex, mark) }
        useCase.dueForRemoval() shouldContainExactly listOf(mark)
        useCase.remove(mark) shouldBe true
        useCase.remove(mark) shouldBe false

        deletions.removed shouldContainExactly listOf(mark)
        events shouldContainExactly listOf(UserDeleted(mark), UserPurged(mark))
    }

    @Test
    fun `an account restored a moment before the clean-up is not removed`() {
        useCase.delete(alex, mark, "mark")
        clock.now = clock.now + Duration.ofDays(29)
        useCase.restore(alex, mark)
        clock.now = clock.now + Duration.ofDays(2)

        useCase.remove(mark) shouldBe false
        useCase.remove(UserId(UUID.randomUUID())) shouldBe false
        deletions.removed.shouldBeEmpty()
    }
}
