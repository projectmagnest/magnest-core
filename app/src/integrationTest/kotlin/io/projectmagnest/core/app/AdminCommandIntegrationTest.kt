package io.projectmagnest.core.app

import com.atlassian.oai.validator.model.Request
import com.jayway.jsonpath.JsonPath
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import io.projectmagnest.core.app.command.AdminCommandLine
import io.projectmagnest.core.app.command.ResetAdminCommand
import io.projectmagnest.core.testing.PostgresTestcontainerConfiguration
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.SpringApplication
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.context.annotation.Import
import org.testcontainers.postgresql.PostgreSQLContainer
import java.io.ByteArrayOutputStream
import java.io.PrintStream
import javax.sql.DataSource

/**
 * The server command for a locked-out admin (CORE-AUTH-12) and the reset link it prints (CORE-AUTH-10), against the
 * running server's database and over its HTTP API.
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = ["magnest.installation-type=home"],
)
@Import(PostgresTestcontainerConfiguration::class)
class AdminCommandIntegrationTest(
    @LocalServerPort private val port: Int,
    @Autowired private val dataSource: DataSource,
    @Autowired private val command: ResetAdminCommand,
    @Autowired private val postgres: PostgreSQLContainer,
) {
    private lateinit var laptop: ApiClient

    @BeforeEach
    fun adminWithSecondFactor() {
        dataSource.resetToFreshInstallation()
        laptop = ApiClient(port)
        laptop.post("/api/v1/setup", ADMIN_FORM).status shouldBe 201
        val secret = JsonPath.read<String>(laptop.post("/api/v1/auth/second-factor/setup", "").body, "$.secret")
        laptop.post("/api/v1/auth/second-factor/confirm", """{"code":"${totpCode(secret, 0)}"}""").status shouldBe 200
    }

    @Test
    @Tag("CORE-AUTH-10")
    @Tag("CORE-AUTH-12")
    fun `the command prints a reset link path and can turn off the second factor`() {
        // when
        val (exitCode, output) = run("robin", "--turn-off-second-factor")

        // then
        exitCode shouldBe 0
        output shouldContain "The second factor of robin is now off."
        output shouldNotContain "http://localhost"
        val token = Regex("""^\s+/reset-password/([A-Za-z0-9_-]{43})$""", RegexOption.MULTILINE).find(output)!!
        val body = """{"token":"${token.groupValues[1]}"}"""

        // when: the admin opens the link
        val check = ApiClient(port).post("/api/v1/auth/password-reset/check", body)

        // then
        check.status shouldBe 200
        check.shouldMatchContract("/api/v1/auth/password-reset/check", Request.Method.POST)
        check.body shouldContain "\"username\":\"robin\""

        // when
        val reset =
            ApiClient(port).post(
                "/api/v1/auth/password-reset",
                """{"token":"${token.groupValues[1]}","newPassword":"new secret"}""",
            )

        // then: signed out everywhere, the new password alone signs in, and the notices are shown once
        reset.status shouldBe 204
        laptop.get("/api/v1/auth/session").status shouldBe 401
        val browser = ApiClient(port)
        browser.post("/api/v1/auth/sign-in", """{"login":"robin","password":"new secret"}""").body shouldContain
            "\"status\":\"signed-in\""
        val session = browser.get("/api/v1/auth/session")
        session.shouldMatchContract("/api/v1/auth/session", Request.Method.GET)
        JsonPath.read<List<String>>(session.body, "$.notices[*].kind").toSet() shouldBe
            setOf("second-factor-off", "password-reset")
        JsonPath.read<List<String>>(session.body, "$.notices[*].id").forEach {
            browser.post("/api/v1/auth/session/notices/$it/seen", "").status shouldBe 204
        }
        browser.get("/api/v1/auth/session").body shouldContain "\"notices\":[]"
        ApiClient(port)
            .post("/api/v1/auth/password-reset", """{"token":"${token.groupValues[1]}","newPassword":"x"}""")
            .status shouldBe 404
    }

    @Test
    @Tag("CORE-AUTH-12")
    fun `without the option the second factor stays on`() {
        val (exitCode, output) = run("ROBIN")

        exitCode shouldBe 0
        output shouldContain "/reset-password/"
        output shouldContain "Every browser, app and extension of robin is signed out."
        // The admin is signed out everywhere (the reset is for someone who lost access); the second factor stays.
        laptop.get("/api/v1/auth/second-factor").status shouldBe 401
        dataSource.connection.use { connection ->
            connection.createStatement().executeQuery("SELECT count(*) FROM auth.second_factor").use {
                it.next()
                it.getInt(1) shouldBe 1
            }
        }
    }

    @Test
    @Tag("CORE-AUTH-12")
    fun `only admins, and a wrong call lists them`() {
        // given
        dataSource.connection.use {
            it.createStatement().use { statement ->
                statement.execute(
                    "INSERT INTO users.app_user (id, username, display_name, password_hash, created_at) " +
                        "VALUES ('00000000-0000-0000-0000-000000000001', 'kim', 'Kim', 'x', now())",
                )
                statement.execute(
                    "INSERT INTO users.user_role (user_id, role) VALUES ('00000000-0000-0000-0000-000000000001', 'member')",
                )
            }
        }

        // then
        run("kim").also { (exitCode, output) ->
            exitCode shouldBe ResetAdminCommand.NO_SUCH_ADMIN
            output shouldContain "There is no active admin with the username \"kim\"."
            output shouldContain "Admins: robin"
        }
        run("nobody").first shouldBe ResetAdminCommand.NO_SUCH_ADMIN
        run().also { (exitCode, output) ->
            exitCode shouldBe ResetAdminCommand.WRONG_USAGE
            output shouldContain ResetAdminCommand.USAGE
        }
        run("robin", "--turn-of-second-factor").first shouldBe ResetAdminCommand.WRONG_USAGE
    }

    @Test
    @Tag("CORE-AUTH-12")
    fun `in command mode nothing listens on a port and no jobs run, runs the command and ends`() {
        // when
        val context =
            AdminCommandLine.start(
                arrayOf(
                    "--magnest.command=reset-admin",
                    "robin",
                    "--magnest.installation-type=home",
                    "--spring.datasource.url=${postgres.jdbcUrl}",
                    "--spring.datasource.username=${postgres.username}",
                    "--spring.datasource.password=${postgres.password}",
                ),
            )

        // then
        // -1: the web server was not started.
        context.environment.getProperty("local.server.port") shouldBe "-1"
        context.containsBean("schedulingConfiguration") shouldBe false
        SpringApplication.exit(context) shouldBe 0
        dataSource.connection.use {
            it.createStatement().use { statement ->
                statement.executeQuery("SELECT count(*) FROM users.one_time_link WHERE used_at IS NULL").use { rows ->
                    rows.next()
                    rows.getInt(1) shouldBe 1
                }
            }
        }
    }

    private fun run(vararg arguments: String): Pair<Int, String> {
        val output = ByteArrayOutputStream()
        val exitCode = PrintStream(output, true, Charsets.UTF_8).use { command.run(arguments.toList(), it) }
        return exitCode to output.toString(Charsets.UTF_8)
    }
}
