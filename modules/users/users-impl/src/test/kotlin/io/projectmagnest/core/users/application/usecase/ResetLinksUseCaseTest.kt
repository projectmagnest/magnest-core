package io.projectmagnest.core.users.application.usecase

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.projectmagnest.core.users.api.AccountNoticeKind
import io.projectmagnest.core.users.api.NewAccount
import io.projectmagnest.core.users.api.UserId
import io.projectmagnest.core.users.domain.InvalidAccountDetailsException
import io.projectmagnest.core.users.domain.ResetLinkInvalidException
import io.projectmagnest.core.users.domain.UserNotFoundException
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import java.time.Duration
import java.time.Instant
import java.util.UUID

@Tag("CORE-AUTH-10")
class ResetLinksUseCaseTest {
    private val clock = MutableClock(Instant.parse("2026-12-20T10:00:00Z"))
    private val users = InMemoryUserRepository()
    private val links = InMemoryOneTimeLinkRepository()
    private val notices = InMemoryAccountNoticeRepository()
    private val hasher = FakePasswordHasher()
    private val useCase = ResetLinksUseCase(users, links, notices, hasher, clock)
    private val robin = CreateFirstAdminUseCase(users, hasher, clock).execute(NewAccount("robin", "Robin", "old", null))

    @Test
    fun `a link sets a new password once and leaves a notice`() {
        // given
        val link = useCase.create(robin.id, createdBy = null)

        // when
        useCase.findUser(link.token)?.id shouldBe robin.id
        val reset = useCase.resetPassword(link.token, "new")

        // then
        reset shouldBe robin.id
        users.passwordHashOf(robin.id) shouldBe "hash(new)"
        AccountNoticesUseCase(notices, clock).open(robin.id).map { it.kind } shouldBe
            listOf(AccountNoticeKind.PASSWORD_RESET)
        useCase.findUser(link.token).shouldBeNull()
        shouldThrow<ResetLinkInvalidException> { useCase.resetPassword(link.token, "again") }.code shouldBe
            "users.link-invalid"
    }

    @Test
    fun `a link expires after 24 hours`() {
        // given
        val link = useCase.create(robin.id, createdBy = null)

        // then
        link.expiresAt shouldBe clock.now + Duration.ofHours(24)
        clock.now += Duration.ofHours(24)
        useCase.findUser(link.token).shouldBeNull()
        shouldThrow<ResetLinkInvalidException> { useCase.resetPassword(link.token, "new") }
        users.passwordHashOf(robin.id) shouldBe "hash(old)"
    }

    @Test
    fun `a new link for the same user cancels the older one`() {
        val older = useCase.create(robin.id, createdBy = null)
        val newer = useCase.create(robin.id, createdBy = robin.id)

        useCase.findUser(older.token).shouldBeNull()
        useCase.findUser(newer.token)?.id shouldBe robin.id
    }

    @Test
    fun `an empty password is refused and the link still works`() {
        val link = useCase.create(robin.id, createdBy = null)

        shouldThrow<InvalidAccountDetailsException> { useCase.resetPassword(link.token, "") }.code shouldBe
            "users.password-invalid"
        useCase.findUser(link.token)?.id shouldBe robin.id
    }

    @Test
    fun `unknown tokens and disabled users get the same answer`() {
        // given
        val link = useCase.create(robin.id, createdBy = null)
        users.disabled += robin.id

        // then
        useCase.findUser(link.token).shouldBeNull()
        shouldThrow<ResetLinkInvalidException> { useCase.resetPassword(link.token, "new") }
        shouldThrow<ResetLinkInvalidException> { useCase.resetPassword("not a token", "new") }
        notices.notices.shouldBeEmpty()
    }

    @Test
    fun `no link for an unknown or disabled user`() {
        shouldThrow<UserNotFoundException> { useCase.create(UserId(UUID.randomUUID()), createdBy = null) }
    }

    @Test
    fun `links are removed a week after they expired`() {
        // given
        useCase.create(robin.id, createdBy = null)
        clock.now += Duration.ofDays(9)
        useCase.create(robin.id, createdBy = null)

        // when
        val removed = useCase.cleanUp()

        // then
        removed shouldBe 1
        links.links shouldHaveSize 1
    }
}
