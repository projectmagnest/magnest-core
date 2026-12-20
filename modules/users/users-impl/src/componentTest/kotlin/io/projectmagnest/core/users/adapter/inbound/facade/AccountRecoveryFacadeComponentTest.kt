package io.projectmagnest.core.users.adapter.inbound.facade

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.projectmagnest.core.testing.ComponentTest
import io.projectmagnest.core.users.api.AccountNoticeKind
import io.projectmagnest.core.users.api.AccountRecoveryFacade
import io.projectmagnest.core.users.api.NewAccount
import io.projectmagnest.core.users.api.UsersFacade
import io.projectmagnest.core.users.application.usecase.ResetLinksUseCase
import io.projectmagnest.core.users.domain.ResetLinkInvalidException
import org.jooq.DSLContext
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import java.util.concurrent.Callable
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors

@ComponentTest
@Tag("CORE-AUTH-10")
class AccountRecoveryFacadeComponentTest(
    @Autowired private val users: UsersFacade,
    @Autowired private val recovery: AccountRecoveryFacade,
    @Autowired private val resetLinks: ResetLinksUseCase,
    @Autowired private val dsl: DSLContext,
) {
    @AfterEach
    fun cleanUp() {
        dsl.execute("DELETE FROM users.app_user")
    }

    @Test
    fun `a reset link sets a new password once, stores only a hash and leaves a notice`() {
        // given
        val robin = users.createFirstAdmin(NewAccount("robin", "Robin", "old", null))
        val link = recovery.createResetLink(robin.id, createdBy = null)

        // then
        link.path shouldBe "/reset-password/${link.token}"
        dsl.fetchCount(dsl.selectFrom("users.one_time_link").where("token_start = ?", link.token.take(6))) shouldBe 1
        dsl.fetchCount(
            dsl.selectFrom("users.one_time_link").where("token_hash::text LIKE ?", "%${link.token}%"),
        ) shouldBe
            0
        recovery.checkResetLink(link.token) shouldBe robin

        // when
        recovery.resetPassword(link.token, "new") shouldBe robin.id

        // then
        users.checkPassword("robin", "new") shouldBe robin
        users.checkPassword("robin", "old").shouldBeNull()
        recovery.openNotices(robin.id).map { it.kind } shouldBe listOf(AccountNoticeKind.PASSWORD_RESET)
        shouldThrow<ResetLinkInvalidException> { recovery.resetPassword(link.token, "again") }
    }

    @Test
    fun `used at the same moment, a link works only once`() {
        // given
        val robin = users.createFirstAdmin(NewAccount("robin", "Robin", "old", null))
        val link = recovery.createResetLink(robin.id, createdBy = null)
        val start = CountDownLatch(1)
        val executor = Executors.newFixedThreadPool(2)

        // when
        val results =
            (1..2)
                .map {
                    executor.submit(
                        Callable {
                            start.await()
                            runCatching { recovery.resetPassword(link.token, "new $it") }.isSuccess
                        },
                    )
                }.also { start.countDown() }
                .map { it.get() }
        executor.shutdown()

        // then
        results.count { it } shouldBe 1
        recovery.openNotices(robin.id).size shouldBe 1
    }

    @Test
    fun `a newer link cancels the older one, notices are seen once`() {
        // given
        val robin = users.createFirstAdmin(NewAccount("robin", "Robin", "old", null))
        val older = recovery.createResetLink(robin.id, createdBy = null)
        val newer = recovery.createResetLink(robin.id, createdBy = robin.id)

        // then
        newer.token shouldNotBe older.token
        shouldThrow<ResetLinkInvalidException> { recovery.checkResetLink(older.token) }
        recovery.checkResetLink(newer.token) shouldBe robin

        // when
        recovery.addNotice(robin.id, AccountNoticeKind.SECOND_FACTOR_OFF)
        val notice = recovery.openNotices(robin.id).single()
        recovery.markNoticeSeen(robin.id, notice.id)

        // then
        recovery.openNotices(robin.id).shouldBeEmpty()
    }

    @Test
    @Tag("CORE-AUTH-12")
    fun `admins can be found by username for the server command`() {
        val robin = users.createFirstAdmin(NewAccount("Robin", "Robin", "old", null))

        users.findActiveUserByUsername(" robin ") shouldBe robin
        users.findActiveUserByUsername("nobody").shouldBeNull()
        users.listActiveAdmins() shouldBe listOf(robin)
    }

    @Test
    fun `the daily clean-up keeps links that are still open`() {
        val robin = users.createFirstAdmin(NewAccount("robin", "Robin", "old", null))
        val link = recovery.createResetLink(robin.id, createdBy = null)

        resetLinks.cleanUp() shouldBe 0
        recovery.checkResetLink(link.token) shouldBe robin
    }
}
