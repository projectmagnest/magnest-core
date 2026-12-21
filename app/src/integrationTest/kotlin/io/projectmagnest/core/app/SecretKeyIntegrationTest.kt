package io.projectmagnest.core.app

import com.jayway.jsonpath.JsonPath
import io.kotest.assertions.throwables.shouldThrowAny
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.projectmagnest.core.testing.PostgresTestcontainerConfiguration
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.builder.SpringApplicationBuilder
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.boot.web.server.context.WebServerApplicationContext
import org.springframework.context.ConfigurableApplicationContext
import org.springframework.context.annotation.Import
import org.springframework.core.NestedExceptionUtils
import org.testcontainers.postgresql.PostgreSQLContainer
import java.nio.file.Files
import java.nio.file.Path
import java.util.Base64
import javax.sql.DataSource

/**
 * The server's secret key must stay with its database (CORE-START-1): a second server starts on the same database with
 * another data folder, as after `./gradlew clean`, a lost Docker volume or a backup restored only in part.
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = ["magnest.installation-type=home"],
)
@Import(PostgresTestcontainerConfiguration::class)
@Tag("CORE-START-1")
class SecretKeyIntegrationTest(
    @LocalServerPort private val port: Int,
    @Autowired private val dataSource: DataSource,
    @Autowired private val postgres: PostgreSQLContainer,
) {
    @TempDir
    lateinit var otherDataDir: Path

    private lateinit var storedCheck: ByteArray
    private lateinit var storedIdentity: ByteArray

    @BeforeEach
    fun adminExists() {
        dataSource.resetToFreshInstallation()
        ApiClient(port).post("/api/v1/setup", ADMIN_FORM).status shouldBe 201
        storedCheck = dataSource.query("SELECT secret_key_check FROM setup.installation") { it.getBytes(1) }
        storedIdentity = dataSource.query("SELECT identity_public_key FROM setup.installation") { it.getBytes(1) }
    }

    @AfterEach
    fun keepTheRunningServersKeys() {
        dataSource.connection.use { connection ->
            connection
                .prepareStatement(
                    "UPDATE setup.installation SET secret_key_check = ?, identity_public_key = ?",
                ).use {
                    it.setBytes(1, storedCheck)
                    it.setBytes(2, storedIdentity)
                    it.executeUpdate()
                }
        }
    }

    @Test
    fun `a missing key file stops the start once users exist, and no new key is created`() {
        val failure = shouldThrowAny { startSecondServer().close() }

        NestedExceptionUtils.getMostSpecificCause(failure).javaClass.simpleName shouldBe "SecretKeyMissingException"
        Files.exists(otherDataDir.resolve("secret.key")) shouldBe false
    }

    @Test
    fun `a key file from another server stops the start`() {
        val otherKey = Base64.getEncoder().encodeToString(ByteArray(32) { 1 })
        Files.writeString(otherDataDir.resolve("secret.key"), otherKey)

        val failure = shouldThrowAny { startSecondServer().close() }

        NestedExceptionUtils.getMostSpecificCause(failure).javaClass.simpleName shouldBe "SecretKeyMismatchException"
        Files.readString(otherDataDir.resolve("secret.key")) shouldBe otherKey
    }

    @Test
    @Tag("CORE-AUTH-5")
    fun `with the setting for a key lost for good, the server starts and recovery codes still sign in`() {
        // given: robin's second factor is on, with a secret encrypted under the running server's key
        val laptop = ApiClient(port).apply { post("/api/v1/auth/sign-in", SIGN_IN_ROBIN) }
        val secret = JsonPath.read<String>(laptop.post("/api/v1/auth/second-factor/setup", "").body, "$.secret")
        val confirmed = laptop.post("/api/v1/auth/second-factor/confirm", """{"code":"${totpCode(secret, 0)}"}""")
        val recoveryCode = JsonPath.read<List<String>>(confirmed.body, "$.codes").first()

        // when: the whole data folder is lost, so the identity key is replaced too
        val replaceBoth = arrayOf("--magnest.replace-lost-secret-key=true", "--magnest.replace-lost-identity=true")
        startSecondServer(*replaceBoth).use { restarted ->
            val restartedPort = (restarted as WebServerApplicationContext).webServer!!.port

            // then: a new key, app codes cannot be checked, recovery codes work
            Files.exists(otherDataDir.resolve("secret.key")) shouldBe true
            val phone = ApiClient(restartedPort).apply { post("/api/v1/auth/sign-in", SIGN_IN_ROBIN) }
            phone.post("/api/v1/auth/sign-in/second-factor", """{"code":"${totpCode(secret, 1)}"}""").run {
                status shouldBe 500
                body shouldContain "auth.second-factor-unreadable"
            }
            phone.post("/api/v1/auth/sign-in/recovery-code", """{"code":"$recoveryCode"}""").status shouldBe 200
        }

        // and the next start without the setting accepts the new key
        startSecondServer().close()
    }

    /** A second server on the same database, with [otherDataDir] as its data folder. */
    private fun startSecondServer(vararg extra: String): ConfigurableApplicationContext =
        SpringApplicationBuilder(MagnestApplication::class.java).run(
            "--magnest.installation-type=home",
            "--server.port=0",
            "--magnest.data-dir=$otherDataDir",
            "--spring.datasource.url=${postgres.jdbcUrl}",
            "--spring.datasource.username=${postgres.username}",
            "--spring.datasource.password=${postgres.password}",
            *extra,
        )

    private fun <T> DataSource.query(
        sql: String,
        read: (java.sql.ResultSet) -> T,
    ): T =
        connection.use { connection ->
            connection.createStatement().use { statement ->
                statement.executeQuery(sql).use {
                    it.next()
                    read(it)
                }
            }
        }
}
