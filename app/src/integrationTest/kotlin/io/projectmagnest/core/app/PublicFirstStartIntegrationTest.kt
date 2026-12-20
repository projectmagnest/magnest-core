package io.projectmagnest.core.app

import com.atlassian.oai.validator.model.Request
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain
import io.projectmagnest.core.testing.PostgresTestcontainerConfiguration
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.builder.SpringApplicationBuilder
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.system.CapturedOutput
import org.springframework.boot.test.system.OutputCaptureExtension
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.boot.web.server.context.WebServerApplicationContext
import org.springframework.context.annotation.Import
import org.springframework.http.HttpHeaders
import org.testcontainers.postgresql.PostgreSQLContainer
import javax.sql.DataSource

/**
 * First start of a public server behind a reverse proxy on this machine (the test client counts as the proxy).
 * The output capture starts before the Spring context, so the setup code line of the start log is captured.
 */
@ExtendWith(OutputCaptureExtension::class)
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = ["magnest.installation-type=public", "magnest.trusted-proxies=127.0.0.1,::1"],
)
@Import(PostgresTestcontainerConfiguration::class)
class PublicFirstStartIntegrationTest(
    @LocalServerPort private val port: Int,
    @Autowired private val dataSource: DataSource,
    @Autowired private val postgres: PostgreSQLContainer,
) {
    @BeforeEach
    fun freshInstallation() {
        dataSource.resetToFreshInstallation()
    }

    private fun throughHttpsProxy(visitor: String = "203.0.113.10") =
        ApiClient(port, mapOf("X-Forwarded-Proto" to "https", "X-Forwarded-For" to visitor))

    private fun setupCode(output: CapturedOutput): String =
        Regex("Setup code: ([0-9A-Z-]+)").findAll(output.all).last().groupValues[1]

    @Test
    @Tag("CORE-START-6")
    fun `over plain HTTP setup is refused, also with the right code`(output: CapturedOutput) {
        val plain = ApiClient(port)

        plain.get("/api/v1/setup").body shouldContain "\"httpsRequired\":true"
        plain.post("/api/v1/setup", withCode(setupCode(output))).run {
            status shouldBe 403
            body shouldContain "setup.https-required"
            shouldMatchContract("/api/v1/setup", Request.Method.POST)
        }
        dataSource.countUsers() shouldBe 0
    }

    @Test
    @Tag("CORE-START-4")
    @Tag("CORE-START-6")
    fun `through the trusted HTTPS proxy, the code from the log creates the admin`(output: CapturedOutput) {
        val browser = throughHttpsProxy()

        browser.get("/api/v1/setup").body.run {
            this shouldContain "\"httpsRequired\":false"
            this shouldContain "\"setupCodeRequired\":true"
        }
        browser.post("/api/v1/setup", withCode(setupCode(output))).status shouldBe 201
        browser.get("/api/v1/auth/session").body shouldContain "\"secureConnection\":true"
    }

    @Test
    @Tag("CORE-START-6")
    @Tag("CORE-AUTH-1")
    fun `signing in works only over HTTPS`(output: CapturedOutput) {
        // given
        throughHttpsProxy().post("/api/v1/setup", withCode(setupCode(output))).status shouldBe 201

        // then
        ApiClient(port).post("/api/v1/auth/sign-in", SIGN_IN_ROBIN).run {
            status shouldBe 403
            body shouldContain "auth.https-required"
            shouldMatchContract("/api/v1/auth/sign-in", Request.Method.POST)
        }
        throughHttpsProxy().post("/api/v1/auth/sign-in", SIGN_IN_ROBIN).run {
            status shouldBe 200
            headers[HttpHeaders.SET_COOKIE].orEmpty().single { it.startsWith("magnest_session=") } shouldContain
                "Secure"
        }
    }

    @Test
    @Tag("CORE-START-4")
    fun `without the right code no admin is created, and repeated wrong codes are slowed down`(output: CapturedOutput) {
        val guesser = throughHttpsProxy(visitor = "198.51.100.66")

        repeat(5) {
            guesser.post("/api/v1/setup", withCode("AAAA-AAAA-AAAA")).run {
                status shouldBe 422
                body shouldContain "setup.wrong-code"
            }
        }
        guesser.post("/api/v1/setup", withCode(setupCode(output))).run {
            status shouldBe 429
            headers.getFirst("Retry-After") shouldBe "30"
            shouldMatchContract("/api/v1/setup", Request.Method.POST)
        }
        dataSource.countUsers() shouldBe 0

        // the owner, at another address, is not blocked
        throughHttpsProxy(visitor = "203.0.113.11").post("/api/v1/setup", withCode(setupCode(output))).status shouldBe
            201
    }

    @Test
    @Tag("CORE-START-4")
    fun `every restart before setup makes a new code, and the old one stops working`(output: CapturedOutput) {
        // given
        val oldCode = setupCode(output)

        // when: the server starts again on the same database, setup still open
        SpringApplicationBuilder(MagnestApplication::class.java)
            .run(
                "--magnest.installation-type=public",
                "--magnest.trusted-proxies=127.0.0.1,::1",
                "--server.port=0",
                "--spring.datasource.url=${postgres.jdbcUrl}",
                "--spring.datasource.username=${postgres.username}",
                "--spring.datasource.password=${postgres.password}",
            ).use { restarted ->
                val restartedPort = (restarted as WebServerApplicationContext).webServer!!.port
                val newCode = setupCode(output)
                val browser =
                    ApiClient(restartedPort, mapOf("X-Forwarded-Proto" to "https", "X-Forwarded-For" to "203.0.113.10"))

                // then
                newCode shouldNotBe oldCode
                browser.post("/api/v1/setup", withCode(oldCode)).status shouldBe 422
                dataSource.countUsers() shouldBe 0
                browser.post("/api/v1/setup", withCode(newCode)).status shouldBe 201
            }
    }

    private fun withCode(code: String) = ADMIN_FORM.replaceFirst("{", """{"setupCode":"$code",""")
}
