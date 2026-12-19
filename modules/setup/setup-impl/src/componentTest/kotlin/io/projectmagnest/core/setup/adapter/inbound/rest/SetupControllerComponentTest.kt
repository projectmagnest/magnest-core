package io.projectmagnest.core.setup.adapter.inbound.rest

import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldStartWith
import io.projectmagnest.core.setup.FakeUsersFacade
import io.projectmagnest.core.testing.ComponentTest
import org.jooq.DSLContext
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.MediaType
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.get
import org.springframework.test.web.servlet.post

/** The setup page on a home server (the default of @ComponentTest). */
@ComponentTest
class SetupControllerComponentTest(
    @Autowired private val mockMvc: MockMvc,
    @Autowired private val users: FakeUsersFacade,
    @Autowired private val dsl: DSLContext,
) {
    @BeforeEach
    fun openSetup() {
        dsl.execute("UPDATE setup.installation SET setup_completed_at = NULL")
        users.created.clear()
    }

    @Test
    fun `while no admin exists, anyone can see that setup is open`() {
        mockMvc.get("/api/v1/setup").andExpect {
            status { isOk() }
            jsonPath("$.open") { value(true) }
            jsonPath("$.setupCodeRequired") { value(false) }
            jsonPath("$.httpsRequired") { value(false) }
            jsonPath("$.secureConnection") { value(false) }
        }
    }

    @Test
    fun `creating the admin signs them in and closes setup`() {
        // when
        val response =
            createAdmin()
                .andExpect {
                    status { isCreated() }
                    jsonPath("$.username") { value("robin") }
                    jsonPath("$.displayName") { value("Robin") }
                }.andReturn()
                .response

        // then
        response.getHeader("Set-Cookie")!! shouldStartWith "magnest_session=fake-"
        users.created.single().email shouldBe "robin@example.com"
        mockMvc.get("/api/v1/setup").andExpect { jsonPath("$.open") { value(false) } }
    }

    @Test
    fun `the setup page works only once`() {
        createAdmin().andExpect { status { isCreated() } }

        createAdmin().andExpect {
            status { isConflict() }
            jsonPath("$.code") { value("setup.already-completed") }
        }
        users.created.size shouldBe 1
    }

    @Test
    fun `the form needs the CSRF token like every change`() {
        mockMvc
            .post("/api/v1/setup") {
                contentType = MediaType.APPLICATION_JSON
                content = BODY
            }.andExpect { status { isForbidden() } }
        users.created.size shouldBe 0
    }

    @Test
    fun `required fields must be present`() {
        mockMvc
            .post("/api/v1/setup") {
                with(csrf())
                contentType = MediaType.APPLICATION_JSON
                content = """{"username":"robin"}"""
            }.andExpect { status { isBadRequest() } }
    }

    private fun createAdmin() =
        mockMvc.post("/api/v1/setup") {
            with(csrf())
            contentType = MediaType.APPLICATION_JSON
            content = BODY
        }

    private companion object {
        const val BODY =
            """{"username":"robin","displayName":"Robin","password":"secret","email":"robin@example.com"}"""
    }
}
