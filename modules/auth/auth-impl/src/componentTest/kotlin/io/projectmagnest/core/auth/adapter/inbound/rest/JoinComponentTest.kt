package io.projectmagnest.core.auth.adapter.inbound.rest

import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.projectmagnest.core.auth.AuthComponentTest
import io.projectmagnest.core.auth.AuthTestClient
import io.projectmagnest.core.auth.FakeHttpsRequirement
import io.projectmagnest.core.auth.FakeInvitationsFacade
import io.projectmagnest.core.auth.FakeUsersFacade
import io.projectmagnest.core.users.api.Role
import io.projectmagnest.core.users.api.UserId
import io.projectmagnest.core.users.api.UserSummary
import org.jooq.DSLContext
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.test.web.servlet.MockMvc
import java.util.UUID

@AuthComponentTest
@Tag("CORE-USER-2")
class JoinComponentTest(
    @Autowired private val mockMvc: MockMvc,
    @Autowired private val invitations: FakeInvitationsFacade,
    @Autowired private val users: FakeUsersFacade,
    @Autowired private val https: FakeHttpsRequirement,
    @Autowired private val dsl: DSLContext,
) {
    private val joinBody = """{"token":"$TOKEN","username":"mark","displayName":"Mark","password":"pw","email":null}"""

    @AfterEach
    fun cleanUp() {
        dsl.execute("DELETE FROM auth.web_session")
        invitations.invitations.clear()
        https.required = false
    }

    @Test
    fun `an invited person sees who invited them, joins without signing in and is signed in at once`() {
        // given
        invitations.invitations[TOKEN] = "Alex"
        val browser = AuthTestClient(mockMvc)

        // when
        browser
            .post("/api/v1/auth/join/check", """{"token":"$TOKEN"}""")
            .andExpect {
                status { isOk() }
                header { string("Cache-Control", "no-store") }
                jsonPath("$.invitedBy") { value("Alex") }
            }
        browser.post("/api/v1/auth/join", joinBody).andExpect { status { isCreated() } }

        // then
        browser.cookie("magnest_session") shouldNotBe null
        browser
            .get("/api/v1/auth/session")
            .andExpect {
                status { isOk() }
                jsonPath("$.username") { value("mark") }
                jsonPath("$.roles[0]") { value("member") }
            }
    }

    @Test
    fun `a used or unknown invitation is refused and nobody is signed in`() {
        val browser = AuthTestClient(mockMvc)

        browser
            .post("/api/v1/auth/join/check", """{"token":"$TOKEN"}""")
            .andExpect {
                status { isNotFound() }
                jsonPath("$.code") { value("users.invitation-invalid") }
            }
        browser.post("/api/v1/auth/join", joinBody).andExpect { status { isNotFound() } }
        browser.cookie("magnest_session") shouldBe null
    }

    @Test
    fun `a browser signed in as someone else is signed in as the new user and its old session ends`() {
        // given
        val robin = UserSummary(UserId(UUID.randomUUID()), "robin", "Robin", setOf(Role.ADMIN, Role.MEMBER))
        users.addUser(robin, "secret", "robin")
        val browser = AuthTestClient(mockMvc)
        browser.signIn("robin", "secret").andExpect { status { isOk() } }
        invitations.invitations[TOKEN] = "Robin"

        // when
        browser.post("/api/v1/auth/join", joinBody).andExpect { status { isCreated() } }

        // then
        browser.get("/api/v1/auth/session").andExpect { jsonPath("$.username") { value("mark") } }
        dsl.fetchCount(dsl.selectFrom("auth.web_session").where("user_id = ?", robin.id.value)) shouldBe 0
    }

    @Test
    @Tag("CORE-START-6")
    fun `a public server accepts joining only over HTTPS`() {
        https.required = true
        invitations.invitations[TOKEN] = "Alex"
        val browser = AuthTestClient(mockMvc)

        browser
            .post("/api/v1/auth/join/check", """{"token":"$TOKEN"}""")
            .andExpect { jsonPath("$.code") { value("auth.https-required") } }
        browser.post("/api/v1/auth/join", joinBody).andExpect { status { isForbidden() } }
        invitations.invitations.containsKey(TOKEN) shouldBe true
    }

    private companion object {
        const val TOKEN = "k7Q2nB9xTr4aWv1eAbCdEfGhIjKlMnOpQrStUvWxYz0"
    }
}
