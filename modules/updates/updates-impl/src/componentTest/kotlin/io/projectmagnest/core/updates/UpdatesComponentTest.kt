package io.projectmagnest.core.updates

import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.projectmagnest.core.testing.ComponentTest
import io.projectmagnest.core.updates.application.port.ChangeGate
import io.projectmagnest.core.updates.application.usecase.AdvanceUpdateRunUseCase
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.context.annotation.Import
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.get
import org.springframework.test.web.servlet.post
import org.springframework.test.web.servlet.put
import java.nio.file.Files
import java.nio.file.Path
import java.util.UUID
import javax.sql.DataSource

/** Admin › Updates over HTTP, with GitHub and the updater as small fake servers (CORE-UPD-1 to 8). */
@ComponentTest
@Import(UpdatesTestFakes::class)
class UpdatesComponentTest(
    @Autowired private val mockMvc: MockMvc,
    @Autowired private val advance: AdvanceUpdateRunUseCase,
    @Autowired private val gate: ChangeGate,
    @Autowired private val copies: FakeCopies,
    @Autowired dataSource: DataSource,
) {
    private val jdbc = JdbcTemplate(dataSource)
    private val admin = UUID.randomUUID().also { UpdatesTestFakes.ADMINS += it }
    private val member = UUID.randomUUID()

    @BeforeEach
    fun reset() {
        jdbc.execute("DELETE FROM updates.run; DELETE FROM updates.release; DELETE FROM updates.dismissal")
        jdbc.execute(
            "UPDATE updates.check_state SET check_enabled = TRUE, last_checked_at = NULL, last_check_failed = FALSE",
        )
        github.calls.clear()
        updater.calls.clear()
        github.answers["GET /releases"] = 200 to RELEASES
        updater.answers["GET /v1/status"] = 200 to """{"phase":"idle"}"""
        updater.answers["POST /v1/downloads"] = 202 to "{}"
        updater.answers["POST /v1/switches"] = 202 to "{}"
        Files.writeString(KEY, "the-shared-key")
        copies.failWith = null
        gate.allowChanges()
    }

    @AfterEach
    fun allowChanges() = gate.allowChanges()

    @Test
    @Tag("CORE-UPD-1")
    fun `only admins see updates`() {
        mockMvc.get("/api/v1/admin/updates") { with(signedInAs(member)) }.andExpect { status { isForbidden() } }
        mockMvc.get("/api/v1/admin/updates") { with(signedInAs(admin, admin = true)) }.andExpect {
            status { isOk() }
            jsonPath("$.currentVersion") { value("0.1.0-alpha.2") }
            jsonPath("$.checkEnabled") { value(true) }
            jsonPath("$.updaterInstalled") { value(true) }
        }
    }

    @Test
    @Tag("CORE-UPD-1")
    @Tag("CORE-UPD-2")
    @Tag("CORE-UPD-3")
    fun `check now asks GitHub's public list and offers the newest version with the notes between`() {
        checkNow().andExpect {
            status { isOk() }
            jsonPath("$.lastCheckFailed") { value(false) }
            jsonPath("$.available.version") { value("0.1.0-alpha.4") }
            jsonPath("$.available.releases.length()") { value(2) }
            jsonPath("$.available.releases[0].version") { value("0.1.0-alpha.4") }
            jsonPath("$.available.releases[0].alpha") { value(true) }
            jsonPath("$.available.releases[0].apiVersion") { value("1.3.0") }
            jsonPath("$.available.releases[0].sections[0].kind") { value("new") }
            jsonPath("$.available.releases[0].sections[0].items[0]") { value("Tags for images") }
            jsonPath("$.available.releases[1].version") { value("0.1.0-alpha.3") }
        }

        // An ordinary request for the public list: nothing about the server or its users.
        val call = github.calls.single()
        call.headers["User-agent"] shouldBe listOf("Magnest")
        call.headers.keys.filterNot { it in PLAIN_HEADERS } shouldBe emptyList()
    }

    @Test
    @Tag("CORE-UPD-2")
    fun `an unreachable GitHub is said on the page only`() {
        github.answers["GET /releases"] = 500 to "{}"

        checkNow().andExpect {
            status { isOk() }
            jsonPath("$.lastCheckFailed") { value(true) }
            jsonPath("$.lastCheckedAt") { exists() }
        }
    }

    @Test
    @Tag("CORE-UPD-2")
    fun `the daily check can be turned off`() {
        mockMvc
            .put("/api/v1/admin/updates/settings") {
                with(signedInAs(admin, admin = true))
                with(csrf())
                contentType = org.springframework.http.MediaType.APPLICATION_JSON
                content = """{"checkEnabled":false}"""
            }.andExpect { jsonPath("$.checkEnabled") { value(false) } }
    }

    @Test
    @Tag("CORE-UPD-1")
    fun `later hides the banner for this admin`() {
        checkNow()
        mockMvc
            .post("/api/v1/admin/updates/dismissals") {
                with(signedInAs(admin, admin = true))
                with(csrf())
                contentType = org.springframework.http.MediaType.APPLICATION_JSON
                content = """{"version":"0.1.0-alpha.4"}"""
            }.andExpect { status { isNoContent() } }

        mockMvc.get("/api/v1/admin/updates") { with(signedInAs(admin, admin = true)) }.andExpect {
            jsonPath("$.dismissed") { value(true) }
            jsonPath("$.available.version") { value("0.1.0-alpha.4") }
        }
    }

    @Test
    @Tag("CORE-UPD-4")
    @Tag("CORE-UPD-5")
    @Tag("CORE-UPD-8")
    fun `update now downloads, makes the copy with changes refused, then asks the updater to switch`() {
        checkNow()

        val body =
            startUpdate(
                "0.1.0-alpha.4",
            ).andExpect { status { isAccepted() } }.andReturn().response.contentAsString
        body shouldContain "\"state\":\"downloading\""
        val runId = Regex(""""id":"([^"]+)"""").find(body)!!.groupValues[1]
        val download = updater.calls.single { it.path == "/v1/downloads" }
        download.headers["Authorization"] shouldBe listOf("Bearer the-shared-key")
        download.body shouldContain "\"version\":\"0.1.0-alpha.4\""
        mockMvc
            .get(
                "/api/v1/updates/state",
            ) { with(signedInAs(member)) }
            .andExpect { jsonPath("$.updating") { value(true) } }

        // one update at a time
        startUpdate("0.1.0-alpha.4").andExpect {
            status { isConflict() }
            jsonPath("$.code") { value("updates.already-running") }
        }

        // when: the updater has the image
        updater.answers["GET /v1/status"] = 200 to """{"phase":"downloaded","runId":"$runId"}"""
        advance.execute()

        // then: the copy was made, changes are refused until Magnest stops, the updater switches
        copies.made shouldBe 1
        updater.calls.single { it.path == "/v1/switches" }.body shouldContain
            "\"copyId\":\"20261225T120000Z_0.1.0-alpha.2\""
        mockMvc
            .put("/api/v1/admin/updates/settings") {
                with(signedInAs(admin, admin = true))
                with(csrf())
                contentType = org.springframework.http.MediaType.APPLICATION_JSON
                content = """{"checkEnabled":false}"""
            }.andExpect {
                status { isServiceUnavailable() }
                header { string("Retry-After", "60") }
                jsonPath("$.code") { value("updates.update-in-progress") }
            }
        mockMvc.get("/api/v1/admin/updates") { with(signedInAs(admin, admin = true)) }.andExpect {
            status { isOk() }
            jsonPath("$.run.state") { value("restarting") }
        }
    }

    @Test
    @Tag("CORE-UPD-8")
    fun `a copy that cannot be made stops the update and says why`() {
        checkNow()
        val body = startUpdate("0.1.0-alpha.4").andReturn().response.contentAsString
        val runId = Regex(""""id":"([^"]+)"""").find(body)!!.groupValues[1]
        updater.answers["GET /v1/status"] = 200 to """{"phase":"downloaded","runId":"$runId"}"""
        copies.failWith = "backup.not-enough-space"

        advance.execute()

        updater.calls.filter { it.path == "/v1/switches" } shouldHaveSize 0
        gate.changesRefused() shouldBe false
        mockMvc.get("/api/v1/admin/updates") { with(signedInAs(admin, admin = true)) }.andExpect {
            jsonPath("$.run.state") { value("failed") }
            jsonPath("$.run.errorCode") { value("backup.not-enough-space") }
        }
    }

    @Test
    @Tag("CORE-UPD-4")
    fun `only the version offered`() {
        checkNow()

        startUpdate("0.1.0-alpha.3").andExpect {
            status { isUnprocessableContent() }
            jsonPath("$.code") { value("updates.not-offered") }
        }
        startUpdate("0.1.0-alpha.4") { with(signedInAs(member)) }.andExpect { status { isForbidden() } }
    }

    @Test
    @Tag("CORE-UPD-7")
    fun `without the updater, Magnest says so and does not start an update`() {
        Files.deleteIfExists(KEY)
        checkNow().andExpect { jsonPath("$.updaterInstalled") { value(false) } }

        startUpdate("0.1.0-alpha.4").andExpect {
            status { isConflict() }
            jsonPath("$.code") { value("updates.updater-missing") }
        }
    }

    private fun checkNow() =
        mockMvc.post("/api/v1/admin/updates/checks") {
            with(signedInAs(admin, admin = true))
            with(csrf())
        }

    private fun startUpdate(
        version: String,
        signIn: org.springframework.test.web.servlet.MockHttpServletRequestDsl.() -> Unit = {
            with(signedInAs(admin, admin = true))
        },
    ) = mockMvc.post("/api/v1/admin/updates/runs") {
        signIn()
        with(csrf())
        contentType = org.springframework.http.MediaType.APPLICATION_JSON
        content = """{"version":"$version"}"""
    }

    companion object {
        val github = FakeHttpServer()
        val updater = FakeHttpServer()
        val KEY: Path = Files.createTempDirectory("updater-key").resolve("key")
        private val PLAIN_HEADERS =
            setOf(
                "Accept",
                "Accept-encoding",
                "User-agent",
                "X-github-api-version",
                "Host",
                "Connection",
                "Content-length",
                "Upgrade",
                "Http2-settings",
            )

        private val NOTES =
            "Magnest %s, API 1.3.0.\\n\\n## What admins have to do\\n\\nNothing beyond the usual update.\\n\\n" +
                "## What's Changed\\n### New\\n* Tags for images by @someone in https://github.com/x/pull/1\\n"

        val RELEASES =
            """
            [
              {"tag_name":"v0.1.0-alpha.4","draft":false,"prerelease":true,"published_at":"2027-01-18T10:00:00Z","body":"${NOTES.format(
                "0.1.0-alpha.4",
            )}"},
              {"tag_name":"v0.1.0-alpha.5","draft":true,"prerelease":true,"published_at":null,"body":"draft"},
              {"tag_name":"v0.1.0-alpha.3","draft":false,"prerelease":true,"published_at":"2027-01-09T10:00:00Z","body":"${NOTES.format(
                "0.1.0-alpha.3",
            )}"},
              {"tag_name":"v0.1.0-alpha.2","draft":false,"prerelease":true,"published_at":"2026-12-30T10:00:00Z","body":""},
              {"tag_name":"not-a-version","draft":false,"prerelease":false,"published_at":"2026-12-30T10:00:00Z","body":""}
            ]
            """.trimIndent()

        @JvmStatic
        @DynamicPropertySource
        fun servers(registry: DynamicPropertyRegistry) {
            registry.add("magnest.updates.releases-url") { "${github.url}/releases" }
            registry.add("magnest.updates.updater-url") { updater.url }
            registry.add("magnest.updates.updater-key-file") { KEY.toString() }
        }
    }
}
