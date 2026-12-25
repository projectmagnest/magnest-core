package io.projectmagnest.core.auth.adapter.inbound.rest

import com.jayway.jsonpath.JsonPath
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldStartWith
import io.projectmagnest.core.auth.AppTokenTestController
import io.projectmagnest.core.auth.AuthComponentTest
import io.projectmagnest.core.auth.AuthTestClient
import io.projectmagnest.core.auth.FakeUsersFacade
import io.projectmagnest.core.users.api.Role
import io.projectmagnest.core.users.api.UserId
import io.projectmagnest.core.users.api.UserSummary
import org.jooq.DSLContext
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpMethod
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.ResultActionsDsl
import org.springframework.test.web.servlet.post
import org.springframework.test.web.servlet.request
import java.net.URI
import java.util.UUID

/** Connecting the Android app and what its token may call, through the real security chain (CORE-AUTH-13). */
@AuthComponentTest
@Tag("CORE-AUTH-13")
class AndroidAppTokenComponentTest(
    @Autowired private val mockMvc: MockMvc,
    @Autowired private val users: FakeUsersFacade,
    @Autowired private val dsl: DSLContext,
) {
    /** An admin: admin features must stay closed to the token anyway. */
    private val kim = UserSummary(UserId(UUID.randomUUID()), "kim", "Kim", setOf(Role.ADMIN, Role.MEMBER))
    private val browser = AuthTestClient(mockMvc)
    private val verifier = "dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"
    private val androidScopes = "images:write library:read library:write"

    @BeforeEach
    fun signIn() {
        users.addUser(kim, "secret", "kim")
        browser.signIn("kim", "secret").andExpect { status { isOk() } }
    }

    @AfterEach
    fun cleanUp() {
        listOf("failed_sign_in", "web_session", "pending_sign_in", "access_token", "authorization_code").forEach {
            dsl.execute("DELETE FROM auth.$it")
        }
    }

    @Test
    fun `the connect page names Magnest for Android and lists its permissions`() {
        AuthTestClient(mockMvc)
            .post("/api/v1/auth/connect/check", android())
            .andExpect {
                status { isOk() }
                jsonPath("$.appName") { value("Magnest for Android") }
                jsonPath("$.appKind") { value("app") }
                jsonPath("$.platform") { value("android") }
                jsonPath("$.scopes.length()") { value(3) }
                jsonPath("$.scopes[0]") { value("images:write") }
                jsonPath("$.scopes[1]") { value("library:read") }
                jsonPath("$.scopes[2]") { value("library:write") }
                jsonPath("$.redirectUri") { value(ANDROID_REDIRECT) }
            }
    }

    @Test
    fun `the Android app returns to its own address with a code and gets a token with its permissions`() {
        // when
        val code = approve()
        val body =
            exchange(code)
                .andExpect {
                    status { isCreated() }
                    header { string(HttpHeaders.CACHE_CONTROL, "no-store") }
                    jsonPath("$.scopes.length()") { value(3) }
                    jsonPath("$.scopes[1]") { value("library:read") }
                    jsonPath("$.user.username") { value("kim") }
                    jsonPath("$.apiVersion") { exists() }
                    jsonPath("$.serverIdentity.publicKey") { exists() }
                }.andReturn()
                .response.contentAsString
        val token = JsonPath.read<String>(body, "$.accessToken")

        // then
        call(token, HttpMethod.GET, "/api/v1/auth/token").andExpect {
            status { isOk() }
            jsonPath("$.appName") { value("Magnest for Android") }
        }
        call(token, HttpMethod.GET, AppTokenTestController.LIBRARY).andExpect { status { isOk() } }
        call(token, HttpMethod.POST, AppTokenTestController.LIBRARY).andExpect { status { isOk() } }
        call(token, HttpMethod.POST, AppTokenTestController.IMAGES).andExpect { status { isOk() } }
        // Collection names: opened for collections:read and, by a second declaration, for library:read.
        call(token, HttpMethod.GET, AppTokenTestController.COLLECTIONS).andExpect { status { isOk() } }
    }

    @Test
    fun `a token with only library read cannot change anything`() {
        val token = connect("library:read")
        call(token, HttpMethod.GET, AppTokenTestController.LIBRARY).andExpect { status { isOk() } }
        call(token, HttpMethod.POST, AppTokenTestController.LIBRARY).andExpect {
            status { isForbidden() }
            jsonPath("$.code") { value("auth.scope-missing") }
        }
        call(token, HttpMethod.POST, AppTokenTestController.IMAGES).andExpect { status { isForbidden() } }
    }

    @Test
    fun `admin features, the account and devices stay closed to the Android app, also for an admin`() {
        // given
        val token = connect()

        // then
        listOf(
            HttpMethod.GET to AppTokenTestController.ADMIN,
            HttpMethod.GET to AppTokenTestController.CLOSED,
            HttpMethod.GET to "/api/v1/admin/users",
            HttpMethod.GET to "/api/v1/auth/devices",
            HttpMethod.DELETE to "/api/v1/auth/devices/${UUID.randomUUID()}",
            HttpMethod.POST to "/api/v1/auth/devices/sign-out-others",
            HttpMethod.GET to "/api/v1/auth/session",
            HttpMethod.DELETE to "/api/v1/auth/session",
            HttpMethod.POST to "/api/v1/auth/password",
            HttpMethod.GET to "/api/v1/auth/second-factor",
            HttpMethod.POST to "/api/v1/auth/second-factor/turn-off",
            HttpMethod.POST to "/api/v1/auth/second-factor/recovery-codes",
            HttpMethod.POST to "/api/v1/auth/connect",
        ).forEach { (method, path) ->
            call(token, method, path, json = "{}").andExpect {
                status { isForbidden() }
                jsonPath("$.code") { value("auth.scope-missing") }
            }
        }
        // The token still works: nothing above signed it out.
        call(token, HttpMethod.GET, AppTokenTestController.LIBRARY).andExpect { status { isOk() } }
    }

    @Test
    fun `the extension can neither ask for the Android app's permissions nor use its address`() {
        AuthTestClient(mockMvc)
            .post("/api/v1/auth/connect/check", extension(scope = "collections:read library:read"))
            .andExpect {
                status { isBadRequest() }
                jsonPath("$.code") { value("auth.scope-invalid") }
            }
        browser
            .post("/api/v1/auth/connect", extension(scope = "library:write"))
            .andExpect { jsonPath("$.code") { value("auth.scope-invalid") } }
        AuthTestClient(mockMvc)
            .post("/api/v1/auth/connect/check", extension(redirectUri = ANDROID_REDIRECT))
            .andExpect { jsonPath("$.code") { value("auth.redirect-uri-invalid") } }
        dsl.fetchCount(dsl.selectFrom("auth.authorization_code")) shouldBe 0
    }

    @Test
    fun `an extension token cannot reach the library endpoints`() {
        // given
        val code = approve(extension())
        val token =
            JsonPath.read<String>(
                exchange(code, clientId = EXTENSION, redirectUri = EXTENSION_REDIRECT)
                    .andExpect { status { isCreated() } }
                    .andReturn()
                    .response.contentAsString,
                "$.accessToken",
            )

        // then
        call(token, HttpMethod.GET, AppTokenTestController.LIBRARY).andExpect {
            status { isForbidden() }
            jsonPath("$.code") { value("auth.scope-missing") }
        }
        call(token, HttpMethod.GET, AppTokenTestController.COLLECTIONS).andExpect { status { isOk() } }
    }

    @Test
    fun `a code given to the Android app cannot be redeemed as another client or another address`() {
        val code = approve()
        exchange(code, clientId = EXTENSION).andExpect { jsonPath("$.code") { value("auth.code-invalid") } }
        exchange(approve(), redirectUri = "io.projectmagnest.android:/other").andExpect {
            jsonPath("$.code") { value("auth.code-invalid") }
        }
    }

    @Test
    fun `a caught code is useless without the app's PKCE verifier`() {
        exchange(approve(), codeVerifier = "x".repeat(43)).andExpect {
            status { isBadRequest() }
            jsonPath("$.code") { value("auth.code-invalid") }
        }
    }

    @Test
    @Tag("CORE-AUTH-8")
    fun `Devices lists Magnest for Android, and signing it out ends its access at once`() {
        // given
        val token = connect()

        // when
        val body =
            browser
                .get("/api/v1/auth/devices")
                .andReturn()
                .response.contentAsString

        // then
        JsonPath.read<String>(body, "$[1].kind") shouldBe "app"
        JsonPath.read<String>(body, "$[1].appName") shouldBe "Magnest for Android"
        browser.delete("/api/v1/auth/devices/${JsonPath.read<String>(body, "$[1].id")}").andExpect {
            status { isNoContent() }
        }
        call(token, HttpMethod.GET, AppTokenTestController.LIBRARY).andExpect {
            status { isUnauthorized() }
            jsonPath("$.code") { value("auth.token-invalid") }
        }
    }

    @Test
    fun `the Android app signs itself out`() {
        val token = connect()
        call(token, HttpMethod.DELETE, "/api/v1/auth/token").andExpect { status { isNoContent() } }
        call(token, HttpMethod.GET, AppTokenTestController.LIBRARY).andExpect { status { isUnauthorized() } }
    }

    private fun connect(scope: String = androidScopes): String =
        JsonPath.read(
            exchange(approve(android(scope)))
                .andExpect { status { isCreated() } }
                .andReturn()
                .response.contentAsString,
            "$.accessToken",
        )

    private fun approve(request: String = android()): String {
        val redirect =
            JsonPath.read<String>(
                browser
                    .post("/api/v1/auth/connect", request)
                    .andExpect { status { isOk() } }
                    .andReturn()
                    .response.contentAsString,
                "$.redirectUrl",
            )
        val redirectUri = JsonPath.read<String>(request, "$.redirectUri")
        redirect shouldStartWith "$redirectUri?code="
        return URI(redirect)
            .rawQuery
            .split('&')
            .first { it.startsWith("code=") }
            .removePrefix("code=")
    }

    private fun exchange(
        code: String,
        clientId: String = ANDROID,
        redirectUri: String = ANDROID_REDIRECT,
        codeVerifier: String = verifier,
    ): ResultActionsDsl =
        mockMvc.post("/api/v1/auth/token") {
            contentType = MediaType.APPLICATION_JSON
            content =
                """{"grantType":"authorization_code","code":"$code","redirectUri":"$redirectUri",
                "clientId":"$clientId","codeVerifier":"$codeVerifier"}"""
        }

    /** As the app sends it: the token in the header, no cookies, no CSRF token. */
    private fun call(
        token: String,
        method: HttpMethod,
        path: String,
        json: String? = null,
    ): ResultActionsDsl =
        mockMvc.request(method, path) {
            header(HttpHeaders.AUTHORIZATION, "Bearer $token")
            if (json != null) {
                contentType = MediaType.APPLICATION_JSON
                content = json
            }
        }

    private fun android(scope: String = androidScopes) = request(ANDROID, ANDROID_REDIRECT, scope, "android")

    private fun extension(
        scope: String = "collections:read images:write",
        redirectUri: String = EXTENSION_REDIRECT,
    ) = request(EXTENSION, redirectUri, scope, "chrome")

    private fun request(
        clientId: String,
        redirectUri: String,
        scope: String,
        platform: String,
    ) = """{"clientId":"$clientId","redirectUri":"$redirectUri",
        "codeChallenge":"E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM","codeChallengeMethod":"S256",
        "scope":"$scope","state":"s-1","platform":"$platform"}"""

    companion object {
        private const val ANDROID = "magnest-android"
        private const val ANDROID_REDIRECT = "io.projectmagnest.android:/connected"
        private const val EXTENSION = "magnest-browser-extension"
        private const val EXTENSION_REDIRECT = "https://abcdefghijklmnopabcdefghijklmnop.chromiumapp.org/connected"
    }
}
