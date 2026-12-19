package io.projectmagnest.core.setup.adapter.inbound.rest

import io.kotest.matchers.shouldBe
import io.projectmagnest.core.setup.FakeUsersFacade
import io.projectmagnest.core.setup.adapter.outbound.memory.RandomSetupCodeProvider
import io.projectmagnest.core.testing.ComponentTest
import org.jooq.DSLContext
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.MediaType
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf
import org.springframework.test.context.TestPropertySource
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.ResultActionsDsl
import org.springframework.test.web.servlet.get
import org.springframework.test.web.servlet.post

/** The setup page on a public server: HTTPS (CORE-START-6) and the setup code (CORE-START-4). */
@ComponentTest
@TestPropertySource(properties = ["magnest.installation-type=public"])
class PublicSetupControllerComponentTest(
    @Autowired private val mockMvc: MockMvc,
    @Autowired private val users: FakeUsersFacade,
    @Autowired private val setupCode: RandomSetupCodeProvider,
    @Autowired private val dsl: DSLContext,
) {
    @BeforeEach
    fun openSetup() {
        dsl.execute("UPDATE setup.installation SET setup_completed_at = NULL")
        users.created.clear()
    }

    @Test
    @Tag("CORE-START-6")
    fun `over plain HTTP the web app is told to use HTTPS and setup is refused`() {
        mockMvc.get("/api/v1/setup").andExpect {
            jsonPath("$.httpsRequired") { value(true) }
            jsonPath("$.secureConnection") { value(false) }
        }
        createAdmin(code = setupCode.current().display, secure = false).andExpect {
            status { isForbidden() }
            jsonPath("$.code") { value("setup.https-required") }
        }
        users.created.size shouldBe 0
    }

    @Test
    @Tag("CORE-START-4")
    fun `over HTTPS the page asks for the code`() {
        mockMvc.get("/api/v1/setup") { secure = true }.andExpect {
            jsonPath("$.httpsRequired") { value(false) }
            jsonPath("$.setupCodeRequired") { value(true) }
        }
    }

    @Test
    @Tag("CORE-START-4")
    fun `the right code creates the admin`() {
        createAdmin(code = setupCode.current().display, address = "198.51.100.1").andExpect { status { isCreated() } }
        users.created.size shouldBe 1
    }

    @Test
    @Tag("CORE-START-4")
    fun `a wrong code creates nothing, and many wrong codes are slowed down`() {
        repeat(5) {
            createAdmin(code = "AAAA-AAAA-AAAA", address = "198.51.100.2").andExpect {
                status { isUnprocessableContent() }
                jsonPath("$.code") { value("setup.wrong-code") }
            }
        }

        createAdmin(code = setupCode.current().display, address = "198.51.100.2").andExpect {
            status { isTooManyRequests() }
            header { string("Retry-After", "30") }
            jsonPath("$.code") { value("setup.too-many-attempts") }
            jsonPath("$.retryAfterSeconds") { value(30) }
        }
        users.created.size shouldBe 0
    }

    private fun createAdmin(
        code: String?,
        secure: Boolean = true,
        address: String = "198.51.100.9",
    ): ResultActionsDsl =
        mockMvc.post("/api/v1/setup") {
            with(csrf())
            this.secure = secure
            with { it.apply { remoteAddr = address } }
            contentType = MediaType.APPLICATION_JSON
            content =
                """{"setupCode":${code?.let {
                    "\"$it\""
                }},"username":"robin","displayName":"Robin","password":"secret"}"""
        }
}
