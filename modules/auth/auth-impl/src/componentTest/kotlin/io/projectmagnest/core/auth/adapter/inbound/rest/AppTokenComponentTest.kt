package io.projectmagnest.core.auth.adapter.inbound.rest

import com.jayway.jsonpath.JsonPath
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldStartWith
import io.projectmagnest.core.auth.AppTokenTestController
import io.projectmagnest.core.auth.AuthComponentTest
import io.projectmagnest.core.auth.AuthTestClient
import io.projectmagnest.core.auth.FakeHttpsRequirement
import io.projectmagnest.core.auth.FakeServerIdentity
import io.projectmagnest.core.auth.FakeUsersFacade
import io.projectmagnest.core.users.api.Role
import io.projectmagnest.core.users.api.UserDisabled
import io.projectmagnest.core.users.api.UserId
import io.projectmagnest.core.users.api.UserSummary
import org.jooq.DSLContext
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.context.ApplicationEventPublisher
import org.springframework.http.HttpHeaders
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.ResultActionsDsl
import org.springframework.test.web.servlet.delete
import org.springframework.test.web.servlet.get
import org.springframework.test.web.servlet.post
import org.springframework.transaction.support.TransactionTemplate
import java.net.URI
import java.security.KeyFactory
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import java.util.UUID

/** Connecting an app or extension and using its token, through the real security chain (CORE-AUTH-7, 8). */
@AuthComponentTest
@Tag("CORE-AUTH-7")
class AppTokenComponentTest(
    @Autowired private val mockMvc: MockMvc,
    @Autowired private val users: FakeUsersFacade,
    @Autowired private val https: FakeHttpsRequirement,
    @Autowired private val identity: FakeServerIdentity,
    @Autowired private val events: ApplicationEventPublisher,
    @Autowired private val transactions: TransactionTemplate,
    @Autowired private val dsl: DSLContext,
) {
    private val robin = UserSummary(UserId(UUID.randomUUID()), "robin", "Robin", setOf(Role.ADMIN, Role.MEMBER))
    private val browser = AuthTestClient(mockMvc)
    private val verifier = "dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"
    private val redirectUri = "https://abcdefghijklmnopabcdefghijklmnop.chromiumapp.org/connected"
    private val extensionOrigin = "chrome-extension://abcdefghijklmnopabcdefghijklmnop"

    @BeforeEach
    fun signIn() {
        users.addUser(robin, "secret", "robin")
        browser.signIn("robin", "secret").andExpect { status { isOk() } }
    }

    @AfterEach
    fun cleanUp() {
        https.required = false
        listOf("failed_sign_in", "web_session", "pending_sign_in", "access_token", "authorization_code").forEach {
            dsl.execute("DELETE FROM auth.$it")
        }
    }

    @Test
    fun `the connect page learns which app asks, before anyone signs in`() {
        AuthTestClient(mockMvc)
            .post("/api/v1/auth/connect/check", connectRequest())
            .andExpect {
                status { isOk() }
                jsonPath("$.appName") { value("Magnest for Chrome") }
                jsonPath("$.appKind") { value("extension") }
                jsonPath("$.scopes[0]") { value("collections:read") }
                jsonPath("$.scopes[1]") { value("images:write") }
                jsonPath("$.state") { value("s-1") }
            }
    }

    @Test
    fun `a request the page must not follow is refused with a reason`() {
        AuthTestClient(mockMvc)
            .post("/api/v1/auth/connect/check", connectRequest(redirectUri = "https://evil.example/"))
            .andExpect {
                status { isBadRequest() }
                jsonPath("$.code") { value("auth.redirect-uri-invalid") }
            }
        AuthTestClient(mockMvc)
            .post("/api/v1/auth/connect/check", connectRequest(method = "plain"))
            .andExpect { jsonPath("$.code") { value("auth.pkce-required") } }
    }

    @Test
    fun `nothing is granted without a signed-in user confirming`() {
        AuthTestClient(mockMvc)
            .post("/api/v1/auth/connect", connectRequest())
            .andExpect { status { isUnauthorized() } }
        dsl.fetchCount(dsl.selectFrom("auth.authorization_code")) shouldBe 0
    }

    @Test
    fun `the app exchanges the code without cookies and gets a token, the user and the server's identity`() {
        // given
        val code = approve()

        // when
        val result =
            exchange(code).andExpect {
                status { isCreated() }
                header { string(HttpHeaders.CACHE_CONTROL, "no-store") }
                jsonPath("$.tokenType") { value("Bearer") }
                jsonPath("$.user.username") { value("robin") }
                jsonPath("$.apiVersion") { exists() }
                jsonPath("$.serverIdentity.algorithm") { value("ed25519") }
            }

        // then
        val body = result.andReturn().response.contentAsString
        val publicKey = JsonPath.read<String>(body, "$.serverIdentity.publicKey")
        Base64.getUrlDecoder().decode(publicKey).contentEquals(identity.publicKey()) shouldBe true
        val token = JsonPath.read<String>(body, "$.accessToken")
        token shouldStartWith "mgn_"
        app(token, "/api/v1/auth/token").andExpect {
            status { isOk() }
            jsonPath("$.user.username") { value("robin") }
            jsonPath("$.appName") { value("Magnest for Chrome") }
            jsonPath("$.deviceId") { value(JsonPath.read<String>(body, "$.deviceId")) }
        }
    }

    @Test
    fun `a code works once, and sent again it also ends the token it gave`() {
        // given
        val code = approve()
        val token = tokenFrom(exchange(code))

        // when
        exchange(code).andExpect {
            status { isBadRequest() }
            jsonPath("$.code") { value("auth.code-invalid") }
        }

        // then
        app(token, "/api/v1/auth/token").andExpect {
            status { isUnauthorized() }
            jsonPath("$.code") { value("auth.token-invalid") }
        }
    }

    @Test
    fun `a wrong verifier gives nothing, and guessing is slowed down`() {
        val code = approve()
        repeat(5) {
            exchange(code, codeVerifier = verifier.reversed()).andExpect {
                jsonPath("$.code") { value("auth.code-invalid") }
            }
        }
        exchange(code).andExpect {
            status { isTooManyRequests() }
            header { exists(HttpHeaders.RETRY_AFTER) }
        }
    }

    @Test
    fun `a token may call only what its permissions open, never admin features, also for an admin`() {
        // given
        val token = connect(scope = "collections:read")

        // then
        app(token, AppTokenTestController.COLLECTIONS).andExpect {
            status { isOk() }
            jsonPath("$.admin") { value(false) }
        }
        appPost(token, AppTokenTestController.IMAGES).andExpect {
            status { isForbidden() }
            jsonPath("$.code") { value("auth.scope-missing") }
        }
        app(token, AppTokenTestController.CLOSED).andExpect { jsonPath("$.code") { value("auth.scope-missing") } }
        app(token, AppTokenTestController.ADMIN).andExpect { jsonPath("$.code") { value("auth.scope-missing") } }
        app(token, "/api/v1/auth/devices").andExpect { jsonPath("$.code") { value("auth.scope-missing") } }
        appPost(token, "/api/v1/auth/connect", connectRequest()).andExpect { status { isForbidden() } }
    }

    @Test
    fun `an app's request needs no CSRF token, gets no cookies, and an extension origin is fine`() {
        // given
        val token = connect()

        // when
        val response =
            appPost(token, AppTokenTestController.IMAGES)
                .andExpect { status { isOk() } }
                .andReturn()
                .response

        // then
        response.getHeaders(HttpHeaders.SET_COOKIE).shouldBeEmpty()
        response.getHeader(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN) shouldBe null
    }

    @Test
    fun `the Authorization header wins over a session cookie, and a bad token is never replaced by it`() {
        // given
        val token = connect()
        val session = browser.cookie("magnest_session")!!

        // then
        mockMvc
            .get("/api/v1/auth/session") {
                header(HttpHeaders.AUTHORIZATION, "Bearer mgn_${"a".repeat(43)}")
                cookie(session)
            }.andExpect {
                status { isUnauthorized() }
                jsonPath("$.code") { value("auth.token-invalid") }
            }
        mockMvc
            .get("/api/v1/auth/devices") {
                header(HttpHeaders.AUTHORIZATION, "Bearer $token")
                cookie(session)
            }.andExpect { status { isForbidden() } }
    }

    @Test
    fun `unknown and malformed tokens answer 401 with a stable code, never a redirect`() {
        listOf("Bearer mgn_${"a".repeat(43)}", "Bearer nonsense", "Basic cm9iaW46c2VjcmV0").forEach { header ->
            mockMvc
                .get("/api/v1/auth/token") { header(HttpHeaders.AUTHORIZATION, header) }
                .andExpect {
                    status { isUnauthorized() }
                    jsonPath("$.code") { value("auth.token-invalid") }
                }
        }
    }

    @Test
    fun `the app signs itself out`() {
        // given
        val token = connect()

        // when
        mockMvc
            .delete("/api/v1/auth/token") { header(HttpHeaders.AUTHORIZATION, "Bearer $token") }
            .andExpect { status { isNoContent() } }

        // then
        app(token, "/api/v1/auth/token").andExpect { status { isUnauthorized() } }
        browser.get("/api/v1/auth/devices").andExpect { jsonPath("$.length()") { value(1) } }
    }

    @Test
    @Tag("CORE-AUTH-8")
    fun `Devices lists the extension, and signing it out ends its access at once`() {
        // given
        val token = connect()

        // when
        val body =
            browser
                .get("/api/v1/auth/devices")
                .andReturn()
                .response.contentAsString

        // then
        JsonPath.read<String>(body, "$[1].kind") shouldBe "extension"
        JsonPath.read<String>(body, "$[1].appName") shouldBe "Magnest for Chrome"
        val deviceId = JsonPath.read<String>(body, "$[1].id")
        browser.delete("/api/v1/auth/devices/$deviceId").andExpect { status { isNoContent() } }
        app(token, AppTokenTestController.COLLECTIONS).andExpect { status { isUnauthorized() } }
    }

    @Test
    @Tag("CORE-AUTH-8")
    fun `signing out all others ends apps too`() {
        val token = connect()
        browser.post("/api/v1/auth/devices/sign-out-others").andExpect { status { isNoContent() } }
        app(token, AppTokenTestController.COLLECTIONS).andExpect { status { isUnauthorized() } }
        browser.get("/api/v1/auth/session").andExpect { status { isOk() } }
    }

    @Test
    @Tag("CORE-AUTH-9")
    fun `changing the password signs out apps`() {
        val token = connect()
        browser
            .post("/api/v1/auth/password", """{"currentPassword":"secret","newPassword":"new"}""")
            .andExpect { status { isNoContent() } }
        app(token, AppTokenTestController.COLLECTIONS).andExpect {
            jsonPath("$.code") { value("auth.token-invalid") }
        }
    }

    @Test
    @Tag("CORE-USER-9")
    fun `a disabled account's token stops working at once`() {
        // given
        val token = connect()

        // when
        transactions.executeWithoutResult { events.publishEvent(UserDisabled(robin.id)) }

        // then
        dsl.fetchCount(dsl.selectFrom("auth.access_token")) shouldBe 0
        app(token, AppTokenTestController.COLLECTIONS).andExpect {
            status { isUnauthorized() }
            jsonPath("$.code") { value("auth.token-invalid") }
        }
    }

    @Test
    fun `a token of a user who is no longer active does not work`() {
        val token = connect()
        users.activeUsers.remove(robin.id)
        app(token, AppTokenTestController.COLLECTIONS).andExpect { status { isUnauthorized() } }
    }

    @Test
    fun `a public server takes tokens and codes only over HTTPS`() {
        // given
        val token = connect()
        val code = approve()

        // when
        https.required = true

        // then
        app(token, AppTokenTestController.COLLECTIONS).andExpect {
            status { isForbidden() }
            jsonPath("$.code") { value("auth.https-required") }
        }
        exchange(code).andExpect { jsonPath("$.code") { value("auth.https-required") } }
        mockMvc
            .get(AppTokenTestController.COLLECTIONS) {
                header(HttpHeaders.AUTHORIZATION, "Bearer $token")
                secure = true
            }.andExpect { status { isOk() } }
    }

    @Test
    fun `the identity key signs what the app sends`() {
        // given
        val message = "magnest-identity-v1\nabc".toByteArray()

        // when
        val signature = identity.sign(message)

        // then
        val raw = identity.publicKey()
        val x509 = Base64.getDecoder().decode("MCowBQYDK2VwAyEA") + raw
        Signature.getInstance("Ed25519").run {
            initVerify(KeyFactory.getInstance("Ed25519").generatePublic(X509EncodedKeySpec(x509)))
            update(message)
            verify(signature)
        } shouldBe true
    }

    private fun connect(scope: String = "collections:read images:write"): String = tokenFrom(exchange(approve(scope)))

    private fun approve(scope: String = "collections:read images:write"): String {
        val body =
            browser
                .post("/api/v1/auth/connect", connectRequest(scope = scope))
                .andExpect { status { isOk() } }
                .andReturn()
                .response.contentAsString
        val redirect = JsonPath.read<String>(body, "$.redirectUrl")
        redirect shouldStartWith "$redirectUri?code="
        return URI(redirect)
            .query
            .split('&')
            .first { it.startsWith("code=") }
            .removePrefix("code=")
    }

    private fun exchange(
        code: String,
        codeVerifier: String = verifier,
    ): ResultActionsDsl =
        mockMvc.post("/api/v1/auth/token") {
            contentType = MediaType.APPLICATION_JSON
            header(HttpHeaders.ORIGIN, extensionOrigin)
            content =
                """{"grantType":"authorization_code","code":"$code","redirectUri":"$redirectUri",
                "clientId":"magnest-browser-extension","codeVerifier":"$codeVerifier"}"""
        }

    private fun tokenFrom(result: ResultActionsDsl): String =
        JsonPath.read(
            result
                .andExpect { status { isCreated() } }
                .andReturn()
                .response.contentAsString,
            "$.accessToken",
        )

    private fun app(
        token: String,
        path: String,
    ): ResultActionsDsl =
        mockMvc.get(path) {
            header(HttpHeaders.AUTHORIZATION, "Bearer $token")
            header(HttpHeaders.ORIGIN, extensionOrigin)
        }

    private fun appPost(
        token: String,
        path: String,
        json: String? = null,
    ): ResultActionsDsl =
        mockMvc.post(path) {
            header(HttpHeaders.AUTHORIZATION, "Bearer $token")
            header(HttpHeaders.ORIGIN, extensionOrigin)
            if (json != null) {
                contentType = MediaType.APPLICATION_JSON
                content = json
            }
        }

    private fun connectRequest(
        scope: String = "collections:read images:write",
        redirectUri: String = this.redirectUri,
        method: String = "S256",
    ) = """{"clientId":"magnest-browser-extension","redirectUri":"$redirectUri",
        "codeChallenge":"E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM","codeChallengeMethod":"$method",
        "scope":"$scope","state":"s-1","platform":"chrome"}"""
}
