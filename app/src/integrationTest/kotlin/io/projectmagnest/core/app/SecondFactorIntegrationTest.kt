package io.projectmagnest.core.app

import com.atlassian.oai.validator.model.Request
import com.jayway.jsonpath.JsonPath
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.projectmagnest.core.testing.PostgresTestcontainerConfiguration
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.context.annotation.Import
import javax.sql.DataSource

/**
 * Second factor, password change and devices across auth, users and setup (whose secret key encrypts the TOTP
 * secrets), over real HTTP and checked against the contract.
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = ["magnest.installation-type=home"],
)
@Import(PostgresTestcontainerConfiguration::class)
class SecondFactorIntegrationTest(
    @LocalServerPort private val port: Int,
    @Autowired private val dataSource: DataSource,
) {
    private lateinit var laptop: ApiClient

    @BeforeEach
    fun adminSignedIn() {
        dataSource.resetToFreshInstallation()
        laptop = ApiClient(port)
        laptop.post("/api/v1/setup", ADMIN_FORM).status shouldBe 201
    }

    @Test
    @Tag("CORE-AUTH-4")
    @Tag("CORE-AUTH-5")
    @Tag("CORE-AUTH-6")
    fun `turn on the second factor, sign in with a code and with a recovery code`() {
        // when
        val setup = laptop.post("/api/v1/auth/second-factor/setup", "")
        setup.shouldMatchContract("/api/v1/auth/second-factor/setup", Request.Method.POST)
        val secret = JsonPath.read<String>(setup.body, "$.secret")
        val confirmed = laptop.post("/api/v1/auth/second-factor/confirm", """{"code":"${totpCode(secret, 0)}"}""")

        // then
        confirmed.status shouldBe 200
        confirmed.shouldMatchContract("/api/v1/auth/second-factor/confirm", Request.Method.POST)
        val recoveryCodes = JsonPath.read<List<String>>(confirmed.body, "$.codes")
        recoveryCodes shouldHaveSize 10
        laptop.get("/api/v1/auth/second-factor").also {
            it.shouldMatchContract("/api/v1/auth/second-factor", Request.Method.GET)
            it.body shouldContain "\"enabled\":true"
        }

        // when: a new browser signs in
        val phone = ApiClient(port)
        val password = phone.post("/api/v1/auth/sign-in", SIGN_IN_ROBIN)

        // then
        password.body shouldContain "\"status\":\"second-factor-required\""
        password.cookie("magnest_session").shouldBeNull()
        password.cookie("magnest_sign_in").shouldNotBeNull()
        val signedIn = phone.post("/api/v1/auth/sign-in/second-factor", """{"code":"${totpCode(secret, 1)}"}""")
        signedIn.status shouldBe 200
        signedIn.shouldMatchContract("/api/v1/auth/sign-in/second-factor", Request.Method.POST)
        phone.get("/api/v1/auth/session").body shouldContain "\"secondFactorEnabled\":true"

        // and with a recovery code
        val tablet = ApiClient(port)
        tablet.post("/api/v1/auth/sign-in", SIGN_IN_ROBIN)
        tablet.post("/api/v1/auth/sign-in/recovery-code", """{"code":"${recoveryCodes[0]}"}""").status shouldBe 200
        laptop.get("/api/v1/auth/second-factor").body shouldContain "\"recoveryCodesLeft\":9"
    }

    @Test
    @Tag("CORE-AUTH-8")
    @Tag("CORE-AUTH-9")
    fun `see the devices, sign one out, change the password`() {
        // given
        val phone =
            ApiClient(
                port,
                mapOf("User-Agent" to "Mozilla/5.0 (Windows NT 10.0; rv:133.0) Gecko/20100101 Firefox/133.0"),
            )
        phone.post("/api/v1/auth/sign-in", SIGN_IN_ROBIN).status shouldBe 200
        val tablet = ApiClient(port)
        tablet.post("/api/v1/auth/sign-in", SIGN_IN_ROBIN).status shouldBe 200

        // when
        val devices = laptop.get("/api/v1/auth/devices")

        // then
        devices.shouldMatchContract("/api/v1/auth/devices", Request.Method.GET)
        JsonPath.read<List<Any>>(devices.body, "$") shouldHaveSize 3
        devices.body shouldContain "\"browserName\":\"Firefox\""
        val phoneId = JsonPath.read<List<String>>(devices.body, "$[?(@.browserName == 'Firefox')].id").single()

        // when
        laptop.delete("/api/v1/auth/devices/$phoneId").status shouldBe 204

        // then
        phone.get("/api/v1/auth/session").status shouldBe 401

        // when
        val changed =
            laptop.post(
                "/api/v1/auth/password",
                """{"currentPassword":"secret","newPassword":"new secret"}""",
            )

        // then
        changed.status shouldBe 204
        tablet.get("/api/v1/auth/session").status shouldBe 401
        laptop.get("/api/v1/auth/session").status shouldBe 200
        ApiClient(port).post("/api/v1/auth/sign-in", """{"login":"robin","password":"new secret"}""").status shouldBe
            200
    }

    @Test
    @Tag("CORE-AUTH-5")
    fun `an app secret the server's secret key cannot open gives a stable error code`() {
        // given: the second factor is on, then its stored secret no longer fits the server's key
        val secret = JsonPath.read<String>(laptop.post("/api/v1/auth/second-factor/setup", "").body, "$.secret")
        laptop.post("/api/v1/auth/second-factor/confirm", """{"code":"${totpCode(secret, 0)}"}""").status shouldBe 200
        dataSource.connection.use {
            it.createStatement().execute(
                "UPDATE auth.second_factor SET secret_encrypted = overlay(secret_encrypted placing '\\x00'::bytea from 20)",
            )
        }
        val phone = ApiClient(port)
        phone.post("/api/v1/auth/sign-in", SIGN_IN_ROBIN)

        // when
        val refused = phone.post("/api/v1/auth/sign-in/second-factor", """{"code":"${totpCode(secret, 1)}"}""")

        // then
        refused.status shouldBe 500
        refused.body shouldContain "\"code\":\"auth.second-factor-unreadable\""
        refused.shouldMatchContract("/api/v1/auth/sign-in/second-factor", Request.Method.POST)
    }
}
