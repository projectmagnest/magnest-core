package io.projectmagnest.core.auth.adapter.inbound.event

import io.kotest.matchers.shouldBe
import io.projectmagnest.core.auth.AuthComponentTest
import io.projectmagnest.core.auth.AuthTestClient
import io.projectmagnest.core.auth.FakeAccountRecoveryFacade
import io.projectmagnest.core.auth.FakeUsersFacade
import io.projectmagnest.core.users.api.AccountAccess
import io.projectmagnest.core.users.api.AccountNoticeKind
import io.projectmagnest.core.users.api.Role
import io.projectmagnest.core.users.api.UserDeleted
import io.projectmagnest.core.users.api.UserDisabled
import io.projectmagnest.core.users.api.UserId
import io.projectmagnest.core.users.api.UserPurged
import io.projectmagnest.core.users.api.UserSummary
import org.jooq.DSLContext
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.context.ApplicationEventPublisher
import org.springframework.test.web.servlet.MockMvc
import org.springframework.transaction.support.TransactionTemplate
import java.time.Instant
import java.util.UUID

@AuthComponentTest
class UserEventsListenerComponentTest(
    @Autowired private val mockMvc: MockMvc,
    @Autowired private val users: FakeUsersFacade,
    @Autowired private val events: ApplicationEventPublisher,
    @Autowired private val transactions: TransactionTemplate,
    @Autowired private val dsl: DSLContext,
    @Autowired private val access: AccountAccess,
    @Autowired private val recovery: FakeAccountRecoveryFacade,
) {
    @AfterEach
    fun cleanUp() {
        dsl.execute("DELETE FROM auth.web_session")
    }

    @AfterEach
    fun cleanUpSecondFactors() {
        dsl.execute("DELETE FROM auth.second_factor")
        dsl.execute("DELETE FROM auth.recovery_code")
        dsl.execute("DELETE FROM auth.failed_sign_in")
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = ["disabled", "deleted"])
    @Tag("CORE-USER-9")
    @Tag("CORE-USER-10")
    fun `a disabled or deleted user is signed out on every device, and nobody else is`(change: String) {
        // given
        val mark = UserSummary(UserId(UUID.randomUUID()), "mark", "Mark", setOf(Role.MEMBER))
        val robin = UserSummary(UserId(UUID.randomUUID()), "robin", "Robin", setOf(Role.MEMBER))
        users.addUser(mark, "pw", "mark")
        users.addUser(robin, "pw", "robin")
        repeat(2) { AuthTestClient(mockMvc).signIn("mark", "pw").andExpect { status { isOk() } } }
        AuthTestClient(mockMvc).signIn("robin", "pw").andExpect { status { isOk() } }
        val event = if (change == "disabled") UserDisabled(mark.id) else UserDeleted(mark.id)

        // when: the users context changes mark in its transaction
        transactions.executeWithoutResult { events.publishEvent(event) }

        // then
        sessionsOf(mark) shouldBe 0
        sessionsOf(robin) shouldBe 1
    }

    @Test
    @Tag("CORE-USER-10")
    fun `an account removed for good leaves nothing behind in auth, and others keep theirs`() {
        // given: second factors, recovery codes and wrong attempts of two users
        val mark = UserId(UUID.randomUUID())
        val robin = UserId(UUID.randomUUID())
        listOf(mark, robin).forEach { user ->
            dsl.execute(
                "INSERT INTO auth.second_factor (user_id, secret_encrypted, enabled_at, created_at) VALUES (?, ?, now(), now())",
                user.value,
                byteArrayOf(1),
            )
            dsl.execute(
                "INSERT INTO auth.recovery_code (id, user_id, code_hash) VALUES (?, ?, ?)",
                UUID.randomUUID(),
                user.value,
                byteArrayOf(2),
            )
            listOf("user:", "second-factor:").forEach { prefix ->
                dsl.execute(
                    "INSERT INTO auth.failed_sign_in (login_key, address, failed_count, last_failed_at) VALUES (?, '10.0.0.1', 2, now())",
                    prefix + user.value,
                )
            }
        }

        // when
        transactions.executeWithoutResult { events.publishEvent(UserPurged(mark)) }

        // then
        listOf("auth.second_factor", "auth.recovery_code").forEach { table ->
            dsl.fetchCount(dsl.selectFrom(table).where("user_id = ?", mark.value)) shouldBe 0
            dsl.fetchCount(dsl.selectFrom(table).where("user_id = ?", robin.value)) shouldBe 1
        }
        dsl.fetchCount(dsl.selectFrom("auth.failed_sign_in").where("login_key like ?", "%${mark.value}")) shouldBe 0
        dsl.fetchCount(dsl.selectFrom("auth.failed_sign_in").where("login_key like ?", "%${robin.value}")) shouldBe 2
    }

    @Test
    @Tag("CORE-USER-8")
    fun `admins see since when a second factor works, and turning it off leaves the user a notice`() {
        val mark = UserId(UUID.randomUUID())
        val adding = UserId(UUID.randomUUID())
        dsl.execute(
            "INSERT INTO auth.second_factor (user_id, secret_encrypted, enabled_at, created_at) VALUES (?, ?, '2026-11-04T09:00:00Z', now())",
            mark.value,
            byteArrayOf(1),
        )
        // still adding the app: it does not work yet, so admins see it as off
        dsl.execute(
            "INSERT INTO auth.second_factor (user_id, secret_encrypted, created_at) VALUES (?, ?, now())",
            adding.value,
            byteArrayOf(1),
        )

        access.secondFactorSince(listOf(mark, adding)) shouldBe mapOf(mark to Instant.parse("2026-11-04T09:00:00Z"))
        transactions.execute { access.turnOffSecondFactor(mark) } shouldBe true
        transactions.execute { access.turnOffSecondFactor(mark) } shouldBe false

        access.secondFactorSince(listOf(mark)) shouldBe emptyMap()
        recovery.notices.filter { it.second == mark }.map { it.third } shouldBe
            listOf(AccountNoticeKind.SECOND_FACTOR_OFF)
    }

    private fun sessionsOf(user: UserSummary) =
        dsl.fetchCount(dsl.selectFrom("auth.web_session").where("user_id = ?", user.id.value))
}
