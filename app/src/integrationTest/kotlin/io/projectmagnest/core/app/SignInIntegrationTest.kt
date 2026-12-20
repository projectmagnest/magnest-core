package io.projectmagnest.core.app

import com.atlassian.oai.validator.model.Request
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.projectmagnest.core.testing.PostgresTestcontainerConfiguration
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.builder.SpringApplicationBuilder
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.boot.web.server.context.WebServerApplicationContext
import org.springframework.context.ApplicationContext
import org.springframework.context.annotation.Import
import org.springframework.security.core.userdetails.UserDetailsService
import org.testcontainers.postgresql.PostgreSQLContainer
import javax.sql.DataSource

/** Signing in on a home server across auth and users, over real HTTP and checked against the contract. */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = ["magnest.installation-type=home"],
)
@Import(PostgresTestcontainerConfiguration::class)
class SignInIntegrationTest(
    @LocalServerPort private val port: Int,
    @Autowired private val dataSource: DataSource,
    @Autowired private val context: ApplicationContext,
    @Autowired private val postgres: PostgreSQLContainer,
) {
    @BeforeEach
    fun adminExists() {
        dataSource.resetToFreshInstallation()
        ApiClient(port).post("/api/v1/setup", ADMIN_FORM).status shouldBe 201
    }

    @Test
    @Tag("CORE-AUTH-1")
    @Tag("CORE-AUTH-3")
    fun `sign in with the username, use the library, sign out`() {
        val browser = ApiClient(port)

        // when
        val signedIn = browser.post("/api/v1/auth/sign-in", """{"login":"Robin","password":"secret"}""")

        // then
        signedIn.status shouldBe 200
        signedIn.body shouldContain "\"status\":\"signed-in\""
        signedIn.shouldMatchContract("/api/v1/auth/sign-in", Request.Method.POST)
        signedIn.cookie("magnest_session").shouldNotBeNull()
        browser.get("/api/v1/auth/session").body shouldContain "\"username\":\"robin\""

        browser.delete("/api/v1/auth/session").status shouldBe 204
        browser.get("/api/v1/auth/session").status shouldBe 401
    }

    @Test
    @Tag("CORE-AUTH-1")
    fun `the email address works as login in any case`() {
        ApiClient(
            port,
        ).post("/api/v1/auth/sign-in", """{"login":"ROBIN@example.com","password":"secret"}""").status shouldBe
            200
    }

    @Test
    @Tag("CORE-AUTH-1")
    fun `a wrong password and an unknown login give the same answer`() {
        val wrongPassword = ApiClient(port).post("/api/v1/auth/sign-in", """{"login":"robin","password":"nope"}""")
        val unknownLogin = ApiClient(port).post("/api/v1/auth/sign-in", """{"login":"nobody","password":"secret"}""")

        wrongPassword.status shouldBe 401
        wrongPassword.shouldMatchContract("/api/v1/auth/sign-in", Request.Method.POST)
        unknownLogin.status shouldBe 401
        unknownLogin.body shouldBe wrongPassword.body
    }

    @Test
    @Tag("CORE-AUTH-1")
    fun `a disabled account cannot sign in`() {
        dataSource.connection.use { it.createStatement().execute("UPDATE users.app_user SET disabled_at = now()") }

        ApiClient(port).post("/api/v1/auth/sign-in", SIGN_IN_ROBIN).run {
            status shouldBe 401
            body shouldContain "auth.wrong-login"
        }
    }

    @Test
    @Tag("CORE-AUTH-2")
    fun `restarting the server does not reset the count of wrong attempts`() {
        // given
        repeat(5) { ApiClient(port).post("/api/v1/auth/sign-in", """{"login":"robin","password":"nope"}""") }

        // when: a second server starts on the same database
        SpringApplicationBuilder(MagnestApplication::class.java)
            .run(
                "--magnest.installation-type=home",
                "--server.port=0",
                "--spring.datasource.url=${postgres.jdbcUrl}",
                "--spring.datasource.username=${postgres.username}",
                "--spring.datasource.password=${postgres.password}",
            ).use { restarted ->
                val restartedPort = (restarted as WebServerApplicationContext).webServer!!.port

                // then
                ApiClient(restartedPort).post("/api/v1/auth/sign-in", SIGN_IN_ROBIN).run {
                    status shouldBe 429
                    headers.getFirst("Retry-After").shouldNotBeNull()
                    shouldMatchContract("/api/v1/auth/sign-in", Request.Method.POST)
                }
            }
    }

    @Test
    @Tag("CORE-AUTH-1")
    fun `the server has no generated Spring Security user`() {
        context.getBeanNamesForType(UserDetailsService::class.java).toList() shouldBe emptyList()
    }
}
