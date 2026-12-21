package io.projectmagnest.core.auth.adapter.inbound.rest

import com.jayway.jsonpath.JsonPath
import io.kotest.matchers.shouldBe
import io.projectmagnest.core.auth.AuthComponentTest
import io.projectmagnest.core.auth.AuthTestClient
import io.projectmagnest.core.auth.AuthTestClient.Companion.appCode
import io.projectmagnest.core.auth.FakeAccountRecoveryFacade
import io.projectmagnest.core.auth.FakeHttpsRequirement
import io.projectmagnest.core.auth.FakeUsersFacade
import io.projectmagnest.core.auth.api.SecondFactorFacade
import io.projectmagnest.core.auth.domain.Totp
import io.projectmagnest.core.users.api.AccountNoticeKind
import io.projectmagnest.core.users.api.Role
import io.projectmagnest.core.users.api.UserId
import io.projectmagnest.core.users.api.UserSummary
import org.jooq.DSLContext
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.post
import java.time.Instant
import java.util.UUID

@AuthComponentTest
class AccountRecoveryComponentTest(
    @Autowired private val mockMvc: MockMvc,
    @Autowired private val users: FakeUsersFacade,
    @Autowired private val recovery: FakeAccountRecoveryFacade,
    @Autowired private val https: FakeHttpsRequirement,
    @Autowired private val secondFactors: SecondFactorFacade,
    @Autowired private val dsl: DSLContext,
) {
    private val robin = UserSummary(UserId(UUID.randomUUID()), "robin", "Robin", setOf(Role.ADMIN, Role.MEMBER))
    private val laptop = AuthTestClient(mockMvc)

    @BeforeEach
    fun signIn() {
        users.addUser(robin, "secret", "robin")
        laptop.signIn("robin", "secret").andExpect { status { isOk() } }
    }

    @AfterEach
    fun cleanUp() {
        listOf("failed_sign_in", "web_session", "pending_sign_in", "second_factor", "recovery_code").forEach {
            dsl.execute("DELETE FROM auth.$it")
        }
        recovery.links.clear()
        recovery.notices.clear()
        https.required = false
    }

    @Test
    @Tag("CORE-AUTH-10")
    fun `a reset link needs no sign-in, sets the password and signs the user out everywhere`() {
        // given
        recovery.addLink(TOKEN, robin)
        val stranger = AuthTestClient(mockMvc)

        // when
        stranger
            .post("/api/v1/auth/password-reset/check", """{"token":"$TOKEN"}""")
            .andExpect {
                status { isOk() }
                header { string("Cache-Control", "no-store") }
                jsonPath("$.username") { value("robin") }
                jsonPath("$.secondFactorEnabled") { value(false) }
            }
        stranger
            .post("/api/v1/auth/password-reset", """{"token":"$TOKEN","newPassword":"new"}""")
            .andExpect { status { isNoContent() } }

        // then
        recovery.newPasswords[robin.id] shouldBe "new"
        laptop.get("/api/v1/auth/session").andExpect { status { isUnauthorized() } }
        stranger
            .post("/api/v1/auth/password-reset", """{"token":"$TOKEN","newPassword":"again"}""")
            .andExpect {
                status { isNotFound() }
                jsonPath("$.code") { value("users.link-invalid") }
            }
    }

    @Test
    @Tag("CORE-AUTH-10")
    fun `the second factor stays on after a reset`() {
        // given
        val secret = turnOnSecondFactor()
        recovery.addLink(TOKEN, robin)

        // when
        AuthTestClient(mockMvc)
            .post("/api/v1/auth/password-reset", """{"token":"$TOKEN","newPassword":"new"}""")
            .andExpect { status { isNoContent() } }

        // then
        users.changePassword(robin.id, "new")
        val browser = AuthTestClient(mockMvc)
        browser.signIn("robin", "new").andExpect { jsonPath("$.status") { value("second-factor-required") } }
        browser
            .post(
                "/api/v1/auth/sign-in/second-factor",
                """{"code":"${appCode(secret, Totp.stepAt(Instant.now()) + 1)}"}""",
            ).andExpect { status { isOk() } }
    }

    @Test
    @Tag("CORE-AUTH-12")
    fun `a reset ends the wait after wrong passwords`() {
        // given
        val guesser = AuthTestClient(mockMvc)
        repeat(6) { guesser.signIn("robin", "wrong") }
        guesser.signIn("robin", "secret").andExpect { status { isTooManyRequests() } }
        recovery.addLink(TOKEN, robin)

        // when
        guesser.post("/api/v1/auth/password-reset", """{"token":"$TOKEN","newPassword":"secret"}""")

        // then
        guesser.signIn("robin", "secret").andExpect { status { isOk() } }
    }

    @Test
    @Tag("CORE-AUTH-10")
    fun `a public server takes reset links only over HTTPS, and every request needs the CSRF token`() {
        recovery.addLink(TOKEN, robin)
        https.required = true

        AuthTestClient(mockMvc)
            .post("/api/v1/auth/password-reset/check", """{"token":"$TOKEN"}""")
            .andExpect { jsonPath("$.code") { value("auth.https-required") } }
        mockMvc
            .post("/api/v1/auth/password-reset") {
                contentType = MediaType.APPLICATION_JSON
                content = """{"token":"$TOKEN","newPassword":"x"}"""
            }.andExpect { status { isForbidden() } }
        recovery.newPasswords[robin.id] shouldBe null
    }

    @Test
    @Tag("CORE-AUTH-10")
    @Tag("CORE-AUTH-12")
    fun `notices come with who-am-I and are shown once`() {
        // given
        turnOnSecondFactor()
        secondFactors.turnOffForUser(robin.id) shouldBe true
        recovery.addNotice(robin.id, AccountNoticeKind.PASSWORD_RESET)
        // Turning the second factor off for someone signs them out everywhere (CORE-USER-8).
        laptop.get("/api/v1/auth/session").andExpect { status { isUnauthorized() } }
        laptop.signIn("robin", "secret").andExpect { status { isOk() } }

        // when
        val body =
            laptop
                .get("/api/v1/auth/session")
                .andExpect {
                    jsonPath("$.secondFactorEnabled") { value(false) }
                    jsonPath("$.notices[0].kind") { value("second-factor-off") }
                    jsonPath("$.notices[1].kind") { value("password-reset") }
                }.andReturn()
                .response.contentAsString
        JsonPath.read<List<String>>(body, "$.notices[*].id").forEach {
            laptop.post("/api/v1/auth/session/notices/$it/seen").andExpect { status { isNoContent() } }
        }

        // then
        laptop.get("/api/v1/auth/session").andExpect { jsonPath("$.notices.length()") { value(0) } }
    }

    private fun turnOnSecondFactor(): String {
        val secret =
            laptop
                .post("/api/v1/auth/second-factor/setup")
                .andReturn()
                .response.contentAsString
                .let { JsonPath.read<String>(it, "$.secret") }
        laptop
            .post("/api/v1/auth/second-factor/confirm", """{"code":"${appCode(secret)}"}""")
            .andExpect { status { isOk() } }
        return secret
    }

    private companion object {
        const val TOKEN = "a-reset-link-token"
    }
}
