package io.projectmagnest.core.auth.adapter.inbound.rest

import com.jayway.jsonpath.JsonPath
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain
import io.projectmagnest.core.auth.AuthComponentTest
import io.projectmagnest.core.auth.AuthTestClient
import io.projectmagnest.core.auth.AuthTestClient.Companion.appCode
import io.projectmagnest.core.auth.AuthTestClient.Companion.decodeBase32
import io.projectmagnest.core.auth.FakeUsersFacade
import io.projectmagnest.core.auth.adapter.outbound.crypto.AesGcmSecretCipher
import io.projectmagnest.core.auth.api.ServerKeys
import io.projectmagnest.core.auth.domain.Totp
import io.projectmagnest.core.users.api.Role
import io.projectmagnest.core.users.api.UserId
import io.projectmagnest.core.users.api.UserSummary
import org.jooq.DSLContext
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.test.web.servlet.MockMvc
import java.time.Instant
import java.util.UUID

@AuthComponentTest
class SecondFactorComponentTest(
    @Autowired private val mockMvc: MockMvc,
    @Autowired private val users: FakeUsersFacade,
    @Autowired private val dsl: DSLContext,
) {
    private val user = UserSummary(UserId(UUID.randomUUID()), "robin", "Robin", setOf(Role.ADMIN))
    private val browser = AuthTestClient(mockMvc)

    @BeforeEach
    fun signInWithoutSecondFactor() {
        users.addUser(user, "secret", "robin")
        browser.signIn("robin", "secret").andExpect { status { isOk() } }
    }

    @AfterEach
    fun cleanUp() {
        listOf("failed_sign_in", "web_session", "second_factor", "recovery_code", "pending_sign_in").forEach {
            dsl.execute("DELETE FROM auth.$it")
        }
    }

    @Test
    @Tag("CORE-AUTH-4")
    fun `adding an authenticator app needs a right first code, then shows 10 recovery codes once`() {
        // given
        browser.get("/api/v1/auth/session").andExpect { jsonPath("$.secondFactorEnabled") { value(false) } }

        // when
        val setup =
            browser
                .post("/api/v1/auth/second-factor/setup")
                .andExpect {
                    status { isOk() }
                    header { string("Cache-Control", "no-store") }
                    jsonPath(
                        "$.otpauthUri",
                    ) { value(org.hamcrest.Matchers.startsWith("otpauth://totp/Magnest%3Arobin?")) }
                }.andReturn()
                .response.contentAsString
        val secret = JsonPath.read<String>(setup, "$.secret")

        // then: not on before a right code
        browser.post("/api/v1/auth/second-factor/confirm", """{"code":"000000"}""").andExpect {
            status { isUnprocessableContent() }
            jsonPath("$.code") { value("auth.wrong-code") }
        }
        browser.get("/api/v1/auth/second-factor").andExpect { jsonPath("$.enabled") { value(false) } }

        // when
        val codes =
            browser
                .post("/api/v1/auth/second-factor/confirm", """{"code":"${appCode(secret)}"}""")
                .andExpect {
                    status { isOk() }
                    header { string("Cache-Control", "no-store") }
                }.andReturn()
                .response.contentAsString
                .let { JsonPath.read<List<String>>(it, "$.codes") }

        // then
        codes shouldHaveSize 10
        browser.get("/api/v1/auth/second-factor").andExpect {
            jsonPath("$.enabled") { value(true) }
            jsonPath("$.recoveryCodesLeft") { value(10) }
            jsonPath("$.enabledAt") { exists() }
        }
        browser.get("/api/v1/auth/session").andExpect { jsonPath("$.secondFactorEnabled") { value(true) } }
        browser.post("/api/v1/auth/second-factor/setup").andExpect {
            status { isConflict() }
            jsonPath("$.code") { value("auth.second-factor-already-on") }
        }
    }

    @Test
    @Tag("CORE-AUTH-4")
    fun `the secret is stored encrypted, and recovery codes only as hashes`() {
        // when
        val (secret, codes) = turnOn()

        // then
        val stored = dsl.fetchValue("SELECT secret_encrypted FROM auth.second_factor") as ByteArray
        String(stored, Charsets.ISO_8859_1) shouldNotBe secret
        stored.size shouldBe 12 + 20 + 16
        val hashes =
            dsl.fetchValues("SELECT code_hash FROM auth.recovery_code").map {
                String(it as ByteArray, Charsets.ISO_8859_1)
            }
        hashes shouldHaveSize 10
        codes.forEach { code -> hashes.none { it.contains(code.replace("-", "")) } shouldBe true }
    }

    @Test
    @Tag("CORE-AUTH-5")
    fun `with the second factor on, signing in needs a code, and each code works once`() {
        // given
        val (secret) = turnOn()
        val nextCode = appCode(secret, Totp.stepAt(Instant.now()) + 1)
        val phone = AuthTestClient(mockMvc)

        // when: the password alone
        phone.signIn("robin", "secret").andExpect {
            status { isOk() }
            jsonPath("$.status") { value("second-factor-required") }
        }

        // then: not signed in, but holding the short-lived sign-in cookie
        phone.cookie("magnest_session").shouldBeNull()
        phone.get("/api/v1/auth/session").andExpect { status { isUnauthorized() } }
        val header =
            phone
                .signIn("robin", "secret")
                .andReturn()
                .response
                .getHeaders("Set-Cookie")
                .single { it.startsWith("magnest_sign_in=") }
        header shouldContain "HttpOnly"
        header shouldContain "SameSite=Strict"
        header shouldContain "Max-Age=300"
        header shouldContain "Path=/api/v1/auth/sign-in"

        // when
        phone.post("/api/v1/auth/sign-in/second-factor", """{"code":"$nextCode"}""").andExpect {
            status { isOk() }
            jsonPath("$.status") { value("signed-in") }
        }

        // then
        phone.get("/api/v1/auth/session").andExpect { status { isOk() } }
        phone.cookie("magnest_sign_in").shouldBeNull()

        // and the same code is refused the next time
        val laptop = AuthTestClient(mockMvc)
        laptop.signIn("robin", "secret").andExpect { jsonPath("$.status") { value("second-factor-required") } }
        laptop.post("/api/v1/auth/sign-in/second-factor", """{"code":"$nextCode"}""").andExpect {
            status { isUnauthorized() }
            jsonPath("$.code") { value("auth.wrong-code") }
        }
        laptop.get("/api/v1/auth/session").andExpect { status { isUnauthorized() } }
    }

    @Test
    @Tag("CORE-AUTH-5")
    fun `an app secret stored under another server key gives a stable error, and a recovery code still signs in`() {
        // given: the secret was stored while the server had another secret key
        val (secret, codes) = turnOn()
        val otherServer =
            AesGcmSecretCipher(
                object : ServerKeys {
                    override fun derive(purpose: String) = ByteArray(32) { 7 }
                },
            )
        dsl.execute("UPDATE auth.second_factor SET secret_encrypted = ?", otherServer.encrypt(decodeBase32(secret)))
        val phone = AuthTestClient(mockMvc)
        phone.signIn("robin", "secret")

        // when
        phone.post("/api/v1/auth/sign-in/second-factor", """{"code":"${appCode(secret)}"}""").andExpect {
            // then: not a wrong code, and not counted as one
            status { isInternalServerError() }
            jsonPath("$.code") { value("auth.second-factor-unreadable") }
        }
        dsl.fetchCount(dsl.selectFrom("auth.failed_sign_in")) shouldBe 0
        phone.post("/api/v1/auth/sign-in/recovery-code", """{"code":"${codes[0]}"}""").andExpect {
            status { isOk() }
            jsonPath("$.status") { value("signed-in") }
        }
    }

    @Test
    @Tag("CORE-AUTH-5")
    fun `the code step without a right password first is refused`() {
        turnOn()
        val stranger = AuthTestClient(mockMvc)

        stranger.post("/api/v1/auth/sign-in/second-factor", """{"code":"123456"}""").andExpect {
            status { isUnauthorized() }
            jsonPath("$.code") { value("auth.sign-in-expired") }
        }
    }

    @Test
    @Tag("CORE-AUTH-2")
    fun `wrong codes are slowed down`() {
        turnOn()
        val phone = AuthTestClient(mockMvc)
        phone.signIn("robin", "secret")

        repeat(5) { phone.post("/api/v1/auth/sign-in/second-factor", """{"code":"000000"}""") }

        phone.post("/api/v1/auth/sign-in/recovery-code", """{"code":"aaaa-aaaa"}""").andExpect {
            status { isTooManyRequests() }
            jsonPath("$.code") { value("auth.too-many-attempts") }
        }
    }

    @Test
    @Tag("CORE-AUTH-6")
    fun `a recovery code signs in once, and new codes replace the old set`() {
        // given
        val (_, codes) = turnOn()
        val phone = AuthTestClient(mockMvc)

        // when
        phone.signIn("robin", "secret")
        phone.post("/api/v1/auth/sign-in/recovery-code", """{"code":"${codes[0].uppercase()}"}""").andExpect {
            status { isOk() }
        }

        // then
        browser.get("/api/v1/auth/second-factor").andExpect { jsonPath("$.recoveryCodesLeft") { value(9) } }
        val again = AuthTestClient(mockMvc)
        again.signIn("robin", "secret")
        again.post("/api/v1/auth/sign-in/recovery-code", """{"code":"${codes[0]}"}""").andExpect {
            status { isUnauthorized() }
        }

        // when
        browser.post("/api/v1/auth/second-factor/recovery-codes", """{"password":"wrong"}""").andExpect {
            status { isUnprocessableContent() }
            jsonPath("$.code") { value("auth.wrong-password") }
        }
        val newCodes =
            browser
                .post("/api/v1/auth/second-factor/recovery-codes", """{"password":"secret"}""")
                .andExpect { status { isOk() } }
                .andReturn()
                .response.contentAsString
                .let { JsonPath.read<List<String>>(it, "$.codes") }

        // then
        browser.get("/api/v1/auth/second-factor").andExpect { jsonPath("$.recoveryCodesLeft") { value(10) } }
        again.post("/api/v1/auth/sign-in/recovery-code", """{"code":"${codes[1]}"}""").andExpect {
            status { isUnauthorized() }
        }
        again.post("/api/v1/auth/sign-in/recovery-code", """{"code":"${newCodes[0]}"}""").andExpect {
            status { isOk() }
        }
    }

    @Test
    @Tag("CORE-AUTH-4")
    fun `turning off needs the password and a code, then the password alone signs in`() {
        // given
        val (_, codes) = turnOn()

        // then
        browser.post("/api/v1/auth/second-factor/turn-off", """{"password":"secret","code":"000000"}""").andExpect {
            status { isUnprocessableContent() }
            jsonPath("$.code") { value("auth.wrong-code") }
        }
        browser
            .post("/api/v1/auth/second-factor/turn-off", """{"password":"wrong","recoveryCode":"${codes[0]}"}""")
            .andExpect { jsonPath("$.code") { value("auth.wrong-password") } }

        // when
        browser
            .post("/api/v1/auth/second-factor/turn-off", """{"password":"secret","recoveryCode":"${codes[0]}"}""")
            .andExpect { status { isNoContent() } }

        // then
        browser.get("/api/v1/auth/second-factor").andExpect {
            jsonPath("$.enabled") { value(false) }
            jsonPath("$.recoveryCodesLeft") { value(0) }
        }
        dsl.fetchCount(dsl.selectFrom("auth.recovery_code")) shouldBe 0
        AuthTestClient(mockMvc).signIn("robin", "secret").andExpect { jsonPath("$.status") { value("signed-in") } }
    }

    @Test
    @Tag("CORE-AUTH-4")
    fun `second factor settings need sign-in`() {
        AuthTestClient(mockMvc).get("/api/v1/auth/second-factor").andExpect { status { isUnauthorized() } }
        AuthTestClient(mockMvc).post("/api/v1/auth/second-factor/setup").andExpect { status { isUnauthorized() } }
    }

    /** Turns robin's second factor on through the API; returns the secret and the recovery codes. */
    private fun turnOn(): Pair<String, List<String>> {
        val secret =
            browser
                .post("/api/v1/auth/second-factor/setup")
                .andReturn()
                .response.contentAsString
                .let { JsonPath.read<String>(it, "$.secret") }
                .shouldNotBeNull()
        val codes =
            browser
                .post("/api/v1/auth/second-factor/confirm", """{"code":"${appCode(secret)}"}""")
                .andExpect { status { isOk() } }
                .andReturn()
                .response.contentAsString
                .let { JsonPath.read<List<String>>(it, "$.codes") }
        return secret to codes
    }
}
