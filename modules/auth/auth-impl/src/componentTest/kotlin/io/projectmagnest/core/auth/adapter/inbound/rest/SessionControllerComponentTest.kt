package io.projectmagnest.core.auth.adapter.inbound.rest

import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.projectmagnest.core.auth.AuthComponentTest
import io.projectmagnest.core.auth.FakeUsersFacade
import io.projectmagnest.core.auth.api.WebSessionFacade
import io.projectmagnest.core.users.api.Role
import io.projectmagnest.core.users.api.UserId
import io.projectmagnest.core.users.api.UserSummary
import jakarta.servlet.http.Cookie
import org.jooq.DSLContext
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.delete
import org.springframework.test.web.servlet.get
import java.util.UUID

@AuthComponentTest
@Tag("CORE-AUTH-3")
class SessionControllerComponentTest(
    @Autowired private val mockMvc: MockMvc,
    @Autowired private val sessions: WebSessionFacade,
    @Autowired private val users: FakeUsersFacade,
    @Autowired private val dsl: DSLContext,
) {
    private val user = UserSummary(UserId(UUID.randomUUID()), "robin", "Robin", setOf(Role.MEMBER, Role.ADMIN))

    @BeforeEach
    fun addUser() {
        users.activeUsers[user.id] = user
    }

    @Test
    fun `nobody is signed in without a session cookie`() {
        mockMvc.get("/api/v1/auth/session").andExpect { status { isUnauthorized() } }
    }

    @Test
    fun `a session cookie signs the browser in`() {
        val cookie = startSession()

        mockMvc.get("/api/v1/auth/session") { cookie(cookie) }.andExpect {
            status { isOk() }
            jsonPath("$.userId") { value(user.id.toString()) }
            jsonPath("$.username") { value("robin") }
            jsonPath("$.displayName") { value("Robin") }
            jsonPath("$.roles[0]") { value("admin") }
            jsonPath("$.roles[1]") { value("member") }
            jsonPath("$.secureConnection") { value(false) }
        }
    }

    @Test
    fun `the session cookie is HttpOnly, SameSite and lasts 30 days`() {
        val header = sessions.startSession(user.id, "test", secure = true).toSetCookieHeader()

        header shouldContain "magnest_session="
        header shouldContain "HttpOnly"
        header shouldContain "SameSite=Lax"
        header shouldContain "Max-Age=2592000"
        header shouldContain "Secure"
    }

    @Test
    fun `signing out needs the CSRF token`() {
        mockMvc.delete("/api/v1/auth/session") { cookie(startSession()) }.andExpect { status { isForbidden() } }
        mockMvc
            .delete("/api/v1/auth/session") {
                cookie(startSession(), csrfCookie())
                header("X-XSRF-TOKEN", "wrong")
            }.andExpect { status { isForbidden() } }
    }

    @Test
    fun `signing out ends access at once and clears the cookie`() {
        // given
        val cookie = startSession()

        // when
        val result =
            mockMvc
                .delete("/api/v1/auth/session") {
                    val csrfCookie = csrfCookie()
                    cookie(cookie, csrfCookie)
                    header("X-XSRF-TOKEN", csrfCookie.value)
                }.andExpect { status { isNoContent() } }
                .andReturn()

        // then
        result.response.getHeader("Set-Cookie").shouldNotBeNull() shouldContain "Max-Age=0"
        mockMvc.get("/api/v1/auth/session") { cookie(cookie) }.andExpect { status { isUnauthorized() } }
    }

    @Test
    fun `a session unused for 30 days no longer works`() {
        // given
        val cookie = startSession()
        dsl.execute("UPDATE auth.web_session SET last_used_at = now() - interval '30 days'")

        // then
        val response =
            mockMvc
                .get("/api/v1/auth/session") { cookie(cookie) }
                .andExpect { status { isUnauthorized() } }
                .andReturn()
                .response
        response.getHeaders("Set-Cookie").any { it.startsWith("magnest_session=") && "Max-Age=0" in it } shouldBe true
    }

    @Test
    fun `using the session renews the cookie`() {
        // given
        val cookie = startSession()
        dsl.execute("UPDATE auth.web_session SET last_used_at = now() - interval '2 days'")

        // then
        val response =
            mockMvc
                .get("/api/v1/auth/session") { cookie(cookie) }
                .andExpect { status { isOk() } }
                .andReturn()
                .response
        response.getHeaders("Set-Cookie").any { it.startsWith("magnest_session=") && "Max-Age=2592000" in it } shouldBe
            true
    }

    @Test
    fun `a disabled user is signed out`() {
        val cookie = startSession()
        users.activeUsers.remove(user.id)

        mockMvc.get("/api/v1/auth/session") { cookie(cookie) }.andExpect { status { isUnauthorized() } }
    }

    @Test
    fun `the web app gets a CSRF cookie it can read`() {
        val result = mockMvc.get("/api/v1/server/anything").andReturn()

        val csrfCookie = result.response.getCookie("XSRF-TOKEN").shouldNotBeNull()
        csrfCookie.isHttpOnly shouldBe false
    }

    @Test
    fun `a signed-in browser keeps its CSRF token, so requests sent at the same time all pass`() {
        val session = startSession()
        val csrf = csrfCookie()

        // A request while signed in neither clears the token nor replaces it.
        val read =
            mockMvc
                .get("/api/v1/auth/session") { cookie(session, csrf) }
                .andExpect { status { isOk() } }
                .andReturn()
        read.response.getHeaders("Set-Cookie").filter { it.startsWith("XSRF-TOKEN=") } shouldBe emptyList()

        // A change sent with the token the browser had before that request still passes.
        mockMvc
            .delete("/api/v1/auth/session") {
                cookie(session, csrf)
                header("X-XSRF-TOKEN", csrf.value)
            }.andExpect { status { isNoContent() } }
    }

    /** What the web app does: read the XSRF-TOKEN cookie from any response and send it back as a header. */
    private fun csrfCookie(): Cookie =
        mockMvc
            .get("/api/v1/auth/session")
            .andReturn()
            .response
            .getCookie("XSRF-TOKEN")
            .shouldNotBeNull()

    private fun startSession(): Cookie {
        val header = sessions.startSession(user.id, "test", secure = false).toSetCookieHeader()
        return Cookie("magnest_session", header.substringAfter("magnest_session=").substringBefore(';'))
    }
}
