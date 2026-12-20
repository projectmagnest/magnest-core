package io.projectmagnest.core.auth.adapter.inbound.rest

import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain
import io.projectmagnest.core.auth.AuthComponentTest
import io.projectmagnest.core.auth.FakeHttpsRequirement
import io.projectmagnest.core.auth.FakeUsersFacade
import io.projectmagnest.core.users.api.Role
import io.projectmagnest.core.users.api.UserId
import io.projectmagnest.core.users.api.UserSummary
import jakarta.servlet.http.Cookie
import org.jooq.DSLContext
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.ResultActionsDsl
import org.springframework.test.web.servlet.get
import org.springframework.test.web.servlet.post
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors

@AuthComponentTest
class SignInComponentTest(
    @Autowired private val mockMvc: MockMvc,
    @Autowired private val users: FakeUsersFacade,
    @Autowired private val https: FakeHttpsRequirement,
    @Autowired private val dsl: DSLContext,
) {
    private val user = UserSummary(UserId(UUID.randomUUID()), "robin", "Robin", setOf(Role.MEMBER))

    @BeforeEach
    fun addUser() {
        users.addUser(user, "secret", "Robin", "Robin@Example.com")
    }

    @AfterEach
    fun cleanUp() {
        https.required = false
        dsl.execute("DELETE FROM auth.failed_sign_in")
        dsl.execute("DELETE FROM auth.web_session")
    }

    @Test
    @Tag("CORE-AUTH-1")
    fun `signing in sets a session cookie that works at once`() {
        // when
        val response =
            signIn("robin", "secret")
                .andExpect {
                    status { isOk() }
                    jsonPath("$.status") { value("signed-in") }
                }.andReturn()
                .response

        // then
        val header = response.getHeaders("Set-Cookie").single { it.startsWith("magnest_session=") }
        header shouldContain "HttpOnly"
        header shouldContain "Max-Age=2592000"
        val session = Cookie("magnest_session", header.substringAfter("=").substringBefore(';'))
        mockMvc.get("/api/v1/auth/session") { cookie(session) }.andExpect {
            status { isOk() }
            jsonPath("$.username") { value("robin") }
        }
    }

    @Test
    @Tag("CORE-AUTH-3")
    fun `signing in gives the browser a new CSRF token, so one planted before is worthless`() {
        // given
        val before = csrfCookie()

        // when
        val response =
            mockMvc
                .post("/api/v1/auth/sign-in") {
                    contentType = MediaType.APPLICATION_JSON
                    content = """{"login":"robin","password":"secret"}"""
                    cookie(before)
                    header("X-XSRF-TOKEN", before.value)
                }.andExpect { status { isOk() } }
                .andReturn()
                .response

        // then
        val after = response.getHeaders("Set-Cookie").last { it.startsWith("XSRF-TOKEN=") }
        val token = after.substringAfter('=').substringBefore(';')
        token shouldNotBe ""
        token shouldNotBe before.value
    }

    @Test
    @Tag("CORE-AUTH-1")
    fun `username and email address both work, in any case`() {
        signIn("ROBIN", "secret").andExpect { status { isOk() } }
        signIn("robin@example.COM", "secret").andExpect { status { isOk() } }
    }

    @Test
    @Tag("CORE-AUTH-1")
    fun `wrong password, unknown login and disabled account get the same answer`() {
        // given
        val disabled = UserSummary(UserId(UUID.randomUUID()), "kim", "Kim", setOf(Role.MEMBER))
        users.addUser(disabled, "secret", "kim")
        users.activeUsers.remove(disabled.id)

        // then
        val bodies =
            listOf("robin" to "wrong", "nobody" to "secret", "kim" to "secret").map { (login, password) ->
                signIn(login, password)
                    .andExpect {
                        status { isUnauthorized() }
                        jsonPath("$.code") { value("auth.wrong-login") }
                    }.andReturn()
                    .response.contentAsString
            }
        bodies.toSet().size shouldBe 1
    }

    @Test
    @Tag("CORE-AUTH-1")
    fun `signing in needs the CSRF token`() {
        mockMvc
            .post("/api/v1/auth/sign-in") {
                contentType = MediaType.APPLICATION_JSON
                content = """{"login":"robin","password":"secret"}"""
            }.andExpect { status { isForbidden() } }
    }

    @Test
    @Tag("CORE-AUTH-2")
    fun `the sixth wrong attempt has to wait, with Retry-After`() {
        repeat(5) { signIn("robin", "wrong").andExpect { status { isUnauthorized() } } }

        signIn("robin", "secret").andExpect {
            status { isTooManyRequests() }
            header { string("Retry-After", "30") }
            jsonPath("$.code") { value("auth.too-many-attempts") }
            jsonPath("$.retryAfterSeconds") { value(30) }
        }
    }

    @Test
    @Tag("CORE-AUTH-2")
    fun `the count is kept in the database, per account and address`() {
        // when
        repeat(3) { signIn("robin", "wrong") }

        // then: one row per account and address, nothing in memory
        dsl.fetchValue(
            "SELECT failed_count FROM auth.failed_sign_in WHERE login_key = ?",
            "user:${user.id.value}",
        ) shouldBe
            3
        dsl.fetchValue("SELECT address FROM auth.failed_sign_in") shouldBe "127.0.0.1"
    }

    @Test
    @Tag("CORE-AUTH-2")
    fun `guessing from another address does not slow down the owner`() {
        repeat(6) { signIn("robin", "wrong", address = "203.0.113.9") }

        signIn("robin", "secret", address = "192.168.1.20").andExpect { status { isOk() } }
    }

    @Test
    @Tag("CORE-AUTH-2")
    fun `parallel wrong guesses are all counted`() {
        // given
        val start = CountDownLatch(1)
        val pool = Executors.newFixedThreadPool(8)

        // when
        val results =
            (1..8)
                .map {
                    pool.submit<Int> {
                        start.await()
                        signIn("robin", "wrong").andReturn().response.status
                    }
                }.also { start.countDown() }
                .map { it.get() }
        pool.shutdown()

        // then: 5 free attempts, after that everyone waits
        results.count { it == 401 } shouldBe 5
        results.count { it == 429 } shouldBe 3
    }

    @Test
    @Tag("CORE-AUTH-1")
    fun `parallel sign-ins of one account from one address all work`() {
        // given: a wrong attempt before, so the count's row exists and the first right one deletes it
        signIn("robin", "wrong").andExpect { status { isUnauthorized() } }
        val start = CountDownLatch(1)
        val pool = Executors.newFixedThreadPool(8)

        // when
        val results =
            (1..8)
                .map {
                    pool.submit<Int> {
                        start.await()
                        signIn("robin", "secret").andReturn().response.status
                    }
                }.also { start.countDown() }
                .map { it.get() }
        pool.shutdown()

        // then
        results shouldBe List(8) { 200 }
    }

    @Test
    @Tag("CORE-START-6")
    fun `a public server refuses sign-in over plain HTTP`() {
        https.required = true

        signIn("robin", "secret").andExpect {
            status { isForbidden() }
            jsonPath("$.code") { value("auth.https-required") }
        }
        signIn("robin", "secret", secure = true).andExpect { status { isOk() } }
    }

    @Test
    @Tag("CORE-AUTH-3")
    fun `signing in as someone else ends the browser's old session`() {
        // given
        val old = sessionCookie(signIn("robin", "secret"))
        val kim = UserSummary(UserId(UUID.randomUUID()), "kim", "Kim", setOf(Role.MEMBER))
        users.addUser(kim, "pw", "kim")

        // when
        signIn("kim", "pw", extraCookie = old).andExpect { status { isOk() } }

        // then
        mockMvc.get("/api/v1/auth/session") { cookie(old) }.andExpect { status { isUnauthorized() } }
        dsl.fetchValues("SELECT user_id FROM auth.web_session").map { it.toString() } shouldContainExactlyInAnyOrder
            listOf(kim.id.value.toString())
    }

    private fun signIn(
        login: String,
        password: String,
        address: String = "127.0.0.1",
        secure: Boolean = false,
        extraCookie: Cookie? = null,
    ): ResultActionsDsl {
        val csrf = csrfCookie()
        return mockMvc.post("/api/v1/auth/sign-in") {
            contentType = MediaType.APPLICATION_JSON
            content = """{"login":"$login","password":"$password"}"""
            cookie(*listOfNotNull(csrf, extraCookie).toTypedArray())
            header("X-XSRF-TOKEN", csrf.value)
            this.secure = secure
            with { it.apply { remoteAddr = address } }
        }
    }

    private fun sessionCookie(result: ResultActionsDsl): Cookie {
        val header =
            result
                .andReturn()
                .response
                .getHeaders("Set-Cookie")
                .single { it.startsWith("magnest_session=") }
        return Cookie("magnest_session", header.substringAfter("=").substringBefore(';'))
    }

    private fun csrfCookie(): Cookie =
        mockMvc
            .get("/api/v1/auth/session")
            .andReturn()
            .response
            .getCookie("XSRF-TOKEN")
            .shouldNotBeNull()
}
