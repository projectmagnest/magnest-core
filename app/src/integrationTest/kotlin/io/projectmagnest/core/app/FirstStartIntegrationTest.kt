package io.projectmagnest.core.app

import com.atlassian.oai.validator.model.Request
import io.kotest.matchers.collections.shouldContainExactly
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
import org.springframework.context.annotation.Import
import org.springframework.core.env.Environment
import org.testcontainers.postgresql.PostgreSQLContainer
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import javax.sql.DataSource

/** First start of a home server across setup, users and auth, over real HTTP. */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = ["magnest.installation-type=home"],
)
@Import(PostgresTestcontainerConfiguration::class)
class FirstStartIntegrationTest(
    @LocalServerPort private val port: Int,
    @Autowired private val dataSource: DataSource,
    @Autowired private val postgres: PostgreSQLContainer,
    @Autowired private val environment: Environment,
) {
    @BeforeEach
    fun freshInstallation() {
        dataSource.resetToFreshInstallation()
    }

    @Test
    @Tag("CORE-START-3")
    fun `the first admin is created, has both roles and is signed in straight away`() {
        val browser = ApiClient(port)

        // given: setup is open
        browser.get("/api/v1/setup").run {
            status shouldBe 200
            body shouldContain "\"open\":true"
            shouldMatchContract("/api/v1/setup", Request.Method.GET)
        }

        // when
        val created = browser.post("/api/v1/setup", ADMIN_FORM)

        // then
        created.status shouldBe 201
        created.shouldMatchContract("/api/v1/setup", Request.Method.POST)
        created.cookie("magnest_session").shouldNotBeNull()
        browser.get("/api/v1/auth/session").run {
            status shouldBe 200
            body shouldContain "\"username\":\"robin\""
            body shouldContain "\"roles\":[\"admin\",\"member\"]"
            body shouldContain "\"secureConnection\":false"
            shouldMatchContract("/api/v1/auth/session", Request.Method.GET)
        }
    }

    @Test
    @Tag("CORE-START-5")
    fun `after the first admin exists, setup is closed`() {
        ApiClient(port).post("/api/v1/setup", ADMIN_FORM).status shouldBe 201

        val stranger = ApiClient(port)
        stranger.get("/api/v1/setup").body shouldContain "\"open\":false"
        stranger.post("/api/v1/setup", ADMIN_FORM.replace("robin", "mallory")).run {
            status shouldBe 409
            body shouldContain "setup.already-completed"
            shouldMatchContract("/api/v1/setup", Request.Method.POST)
        }
        dataSource.countUsers() shouldBe 1
    }

    @Test
    @Tag("CORE-START-5")
    fun `two people submitting at the same moment create only one admin`() {
        // given
        val people = (1..2).map { ApiClient(port).also { it.get("/api/v1/setup") } }
        val start = CountDownLatch(1)

        // when
        val statuses =
            Executors.newVirtualThreadPerTaskExecutor().use { executor ->
                people
                    .mapIndexed { index, person ->
                        executor.submit<Int> {
                            start.await()
                            person.post("/api/v1/setup", ADMIN_FORM.replace("robin", "person$index")).status
                        }
                    }.also { start.countDown() }
                    .map { it.get() }
            }

        // then
        statuses.sorted() shouldContainExactly listOf(201, 409)
        dataSource.countUsers() shouldBe 1
    }

    @Test
    @Tag("CORE-START-3")
    fun `invalid input is refused with a stable code and creates nothing`() {
        ApiClient(port).post("/api/v1/setup", ADMIN_FORM.replace("\"robin\",", "\"ro@bin\",")).run {
            status shouldBe 422
            body shouldContain "users.username-invalid"
            shouldMatchContract("/api/v1/setup", Request.Method.POST)
        }
        dataSource.countUsers() shouldBe 0
        ApiClient(port).get("/api/v1/setup").body shouldContain "\"open\":true"
    }

    @Test
    fun `a form without required fields gets a problem with a stable code`() {
        ApiClient(port).post("/api/v1/setup", """{"username":"robin"}""").run {
            status shouldBe 400
            body shouldContain "request.http-400"
            shouldMatchContract("/api/v1/setup", Request.Method.POST)
        }
    }

    @Test
    @Tag("CORE-AUTH-3")
    fun `signing out ends access in that browser`() {
        val browser = ApiClient(port)
        browser.post("/api/v1/setup", ADMIN_FORM)
        val session = browser.cookies.getValue("magnest_session")

        browser.delete("/api/v1/auth/session").status shouldBe 204

        browser.get("/api/v1/auth/session").status shouldBe 401
        val oldCookie = ApiClient(port).apply { cookies["magnest_session"] = session }
        oldCookie.get("/api/v1/auth/session").status shouldBe 401
    }

    @Test
    @Tag("CORE-START-1")
    @Tag("CORE-START-5")
    fun `after a restart setup stays closed and the secret key is the same`() {
        // given
        ApiClient(port).post("/api/v1/setup", ADMIN_FORM).status shouldBe 201
        val keyFile = Path.of(environment.getRequiredProperty("magnest.data-dir")).resolve("secret.key")
        val key = Files.readString(keyFile)

        // when: a second server starts on the same database and data folder
        // Command-line arguments: they win over application.yml, like environment variables in Docker.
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
                ApiClient(restartedPort).get("/api/v1/setup").body shouldContain "\"open\":false"
                Files.readString(keyFile) shouldBe key
            }
    }
}
