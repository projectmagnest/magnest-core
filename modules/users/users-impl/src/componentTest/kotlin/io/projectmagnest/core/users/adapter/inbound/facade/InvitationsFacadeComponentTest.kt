package io.projectmagnest.core.users.adapter.inbound.facade

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.projectmagnest.core.common.error.MagnestException
import io.projectmagnest.core.testing.ComponentTest
import io.projectmagnest.core.users.api.InvitationsFacade
import io.projectmagnest.core.users.api.NewAccount
import io.projectmagnest.core.users.api.Role
import io.projectmagnest.core.users.api.UserSummary
import io.projectmagnest.core.users.api.UsersFacade
import io.projectmagnest.core.users.application.usecase.InvitationsUseCase
import io.projectmagnest.core.users.domain.InvitationInvalidException
import org.jooq.DSLContext
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import java.util.concurrent.Callable
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors

@ComponentTest
@Tag("CORE-USER-2")
class InvitationsFacadeComponentTest(
    @Autowired private val users: UsersFacade,
    @Autowired private val invitations: InvitationsFacade,
    @Autowired private val useCase: InvitationsUseCase,
    @Autowired private val dsl: DSLContext,
) {
    private lateinit var alex: UserSummary

    @BeforeEach
    fun admin() {
        alex = users.createFirstAdmin(NewAccount("alex", "Alex", "secret", "alex@example.com"))
    }

    @AfterEach
    fun cleanUp() {
        // Invitations refer to their admin without a foreign key (created_by), so they go first.
        dsl.execute("DELETE FROM users.one_time_link")
        dsl.execute("DELETE FROM users.app_user")
    }

    private fun token() = useCase.create(alex.id).path.removePrefix("/join/")

    @Test
    fun `joining creates a Member who can sign in, and the link works once`() {
        val token = token()

        val mark = invitations.join(token, NewAccount(" mark ", "Mark Lysenko", "pw", "Mark@Example.com"))

        mark.roles shouldBe setOf(Role.MEMBER)
        users.checkPassword("mark@example.com", "pw") shouldBe mark
        shouldThrow<InvitationInvalidException> { invitations.join(token, NewAccount("other", "O", "pw", null)) }
    }

    @Test
    fun `used at the same moment, an invitation creates only one account`() {
        val token = token()
        val start = CountDownLatch(1)
        val executor = Executors.newFixedThreadPool(2)

        val results =
            (1..2)
                .map { n ->
                    executor.submit(
                        Callable {
                            start.await()
                            runCatching {
                                invitations.join(
                                    token,
                                    NewAccount("user$n", "User $n", "pw", null),
                                )
                            }.isSuccess
                        },
                    )
                }.also { start.countDown() }
                .map { it.get() }
        executor.shutdown()

        results.count { it } shouldBe 1
        dsl.fetchCount(dsl.selectFrom("users.app_user")) shouldBe 2
    }

    @Test
    @Tag("CORE-USER-10")
    fun `usernames and email addresses of deleted accounts stay taken`() {
        val gone = invitations.join(token(), NewAccount("taras", "Taras", "pw", "taras@example.com"))
        dsl.execute("UPDATE users.app_user SET deleted_at = now() WHERE id = ?", gone.id.value)
        val token = token()

        shouldThrow<MagnestException> { invitations.join(token, NewAccount("TARAS", "T", "pw", null)) }.code shouldBe
            "users.username-taken"
        shouldThrow<MagnestException> {
            invitations.join(token, NewAccount("new", "T", "pw", "taras@example.com"))
        }.code shouldBe "users.email-taken"
        shouldThrow<MagnestException> {
            invitations.join(token, NewAccount("alex", "T", "pw", "ALEX@example.com"))
        }.code shouldBe "users.username-and-email-taken"
        invitations.checkInvitation(token).invitedBy shouldBe "Alex"
    }

    @Test
    @Tag("CORE-USER-1")
    fun `an invitation stops working when its admin is disabled, deleted or loses the role`() {
        val token = token()

        dsl.execute("UPDATE users.app_user SET disabled_at = now() WHERE id = ?", alex.id.value)
        shouldThrow<InvitationInvalidException> { invitations.checkInvitation(token) }
        dsl.execute("UPDATE users.app_user SET disabled_at = NULL, deleted_at = now() WHERE id = ?", alex.id.value)
        shouldThrow<InvitationInvalidException> { invitations.join(token, NewAccount("mark", "M", "pw", null)) }
        dsl.execute("UPDATE users.app_user SET deleted_at = NULL WHERE id = ?", alex.id.value)
        dsl.execute("DELETE FROM users.user_role WHERE user_id = ? AND role = 'admin'", alex.id.value)
        shouldThrow<InvitationInvalidException> { invitations.checkInvitation(token) }
    }

    @Test
    fun `the same username twice at the same moment gives one account and one clear error`() {
        val tokens = listOf(token(), token())
        val start = CountDownLatch(1)
        val executor = Executors.newFixedThreadPool(2)

        val results =
            tokens
                .map { token ->
                    executor.submit(
                        Callable {
                            start.await()
                            runCatching { invitations.join(token, NewAccount("mark", "Mark", "pw", null)) }
                        },
                    )
                }.also { start.countDown() }
                .map { it.get() }
        executor.shutdown()

        results.count { it.isSuccess } shouldBe 1
        (results.single { it.isFailure }.exceptionOrNull() as MagnestException).code shouldBe "users.username-taken"
    }
}
