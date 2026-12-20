package io.projectmagnest.core.users.application.usecase

import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.projectmagnest.core.users.api.AccountNoticeKind
import io.projectmagnest.core.users.api.UserId
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import java.time.Duration
import java.time.Instant
import java.util.UUID

@Tag("CORE-AUTH-10")
class AccountNoticesUseCaseTest {
    private val clock = MutableClock(Instant.parse("2026-12-20T10:00:00Z"))
    private val useCase = AccountNoticesUseCase(InMemoryAccountNoticeRepository(), clock)
    private val robin = UserId(UUID.randomUUID())
    private val alex = UserId(UUID.randomUUID())

    @Test
    fun `notices are open until seen, oldest first, and only the owner can mark them`() {
        // given
        useCase.add(robin, AccountNoticeKind.PASSWORD_RESET)
        clock.now += Duration.ofMinutes(1)
        useCase.add(robin, AccountNoticeKind.SECOND_FACTOR_OFF)
        val open = useCase.open(robin)

        // then
        open.map { it.kind } shouldBe listOf(AccountNoticeKind.PASSWORD_RESET, AccountNoticeKind.SECOND_FACTOR_OFF)
        useCase.open(alex).shouldBeEmpty()

        // when
        useCase.markSeen(alex, open[0].id)
        useCase.markSeen(robin, open[1].id)

        // then
        useCase.open(robin) shouldBe listOf(open[0])
    }
}
