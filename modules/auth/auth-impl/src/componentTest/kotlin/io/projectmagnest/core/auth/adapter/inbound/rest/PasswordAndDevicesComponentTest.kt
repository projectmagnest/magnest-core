package io.projectmagnest.core.auth.adapter.inbound.rest

import com.jayway.jsonpath.JsonPath
import io.kotest.matchers.shouldBe
import io.projectmagnest.core.auth.AuthComponentTest
import io.projectmagnest.core.auth.AuthTestClient
import io.projectmagnest.core.auth.FakeUsersFacade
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
import java.util.UUID

@AuthComponentTest
class PasswordAndDevicesComponentTest(
    @Autowired private val mockMvc: MockMvc,
    @Autowired private val users: FakeUsersFacade,
    @Autowired private val dsl: DSLContext,
) {
    private val robin = UserSummary(UserId(UUID.randomUUID()), "robin", "Robin", setOf(Role.MEMBER))
    private val kim = UserSummary(UserId(UUID.randomUUID()), "kim", "Kim", setOf(Role.MEMBER))
    private val laptop = AuthTestClient(mockMvc)
    private val phone = AuthTestClient(mockMvc)

    @BeforeEach
    fun signIn() {
        users.addUser(robin, "secret", "robin")
        users.addUser(kim, "pw", "kim")
        laptop.signIn("robin", "secret").andExpect { status { isOk() } }
        phone.signIn("robin", "secret").andExpect { status { isOk() } }
    }

    @AfterEach
    fun cleanUp() {
        listOf("failed_sign_in", "web_session", "pending_sign_in").forEach { dsl.execute("DELETE FROM auth.$it") }
    }

    @Test
    @Tag("CORE-AUTH-9")
    fun `changing the password keeps this browser and signs out the others at once`() {
        // when
        laptop
            .post("/api/v1/auth/password", """{"currentPassword":"secret","newPassword":"x"}""")
            .andExpect { status { isNoContent() } }

        // then
        laptop.get("/api/v1/auth/session").andExpect { status { isOk() } }
        phone.get("/api/v1/auth/session").andExpect { status { isUnauthorized() } }
        AuthTestClient(mockMvc).signIn("robin", "secret").andExpect { status { isUnauthorized() } }
        AuthTestClient(mockMvc).signIn("robin", "x").andExpect { status { isOk() } }
    }

    @Test
    @Tag("CORE-AUTH-9")
    fun `a wrong current password changes nothing`() {
        laptop
            .post("/api/v1/auth/password", """{"currentPassword":"wrong","newPassword":"x"}""")
            .andExpect {
                status { isUnprocessableContent() }
                jsonPath("$.code") { value("auth.wrong-password") }
            }

        phone.get("/api/v1/auth/session").andExpect { status { isOk() } }
    }

    @Test
    @Tag("CORE-AUTH-8")
    fun `the device list shows every browser of the user, this one marked`() {
        // given
        AuthTestClient(mockMvc).signIn("kim", "pw")

        // when
        val body =
            laptop
                .get("/api/v1/auth/devices")
                .andExpect {
                    status { isOk() }
                    jsonPath("$.length()") { value(2) }
                    jsonPath("$[0].current") { value(true) }
                    jsonPath("$[0].kind") { value("browser") }
                    jsonPath("$[1].current") { value(false) }
                }.andReturn()
                .response.contentAsString

        // then
        JsonPath.read<String>(body, "$[0].id") shouldBe sessionId(laptop)
    }

    @Test
    @Tag("CORE-AUTH-8")
    fun `signing out another device ends its access at once`() {
        // when
        laptop.delete("/api/v1/auth/devices/${sessionId(phone)}").andExpect { status { isNoContent() } }

        // then
        phone.get("/api/v1/auth/session").andExpect { status { isUnauthorized() } }
        laptop.get("/api/v1/auth/session").andExpect { status { isOk() } }
    }

    @Test
    @Tag("CORE-AUTH-8")
    fun `another user's device cannot be signed out`() {
        val kims = AuthTestClient(mockMvc).also { it.signIn("kim", "pw") }

        laptop.delete("/api/v1/auth/devices/${sessionId(kims)}").andExpect {
            status { isNotFound() }
            jsonPath("$.code") { value("auth.device-not-found") }
        }
        kims.get("/api/v1/auth/session").andExpect { status { isOk() } }
    }

    @Test
    @Tag("CORE-AUTH-8")
    fun `signing out all others keeps this browser`() {
        val third = AuthTestClient(mockMvc).also { it.signIn("robin", "secret") }

        laptop.post("/api/v1/auth/devices/sign-out-others").andExpect { status { isNoContent() } }

        laptop.get("/api/v1/auth/session").andExpect { status { isOk() } }
        phone.get("/api/v1/auth/session").andExpect { status { isUnauthorized() } }
        third.get("/api/v1/auth/session").andExpect { status { isUnauthorized() } }
    }

    /** The id of the browser's session, as the device list shows it. */
    private fun sessionId(client: AuthTestClient): String =
        client
            .get("/api/v1/auth/devices")
            .andReturn()
            .response.contentAsString
            .let { JsonPath.read<List<Map<String, Any>>>(it, "$[?(@.current == true)]") }
            .single()["id"]
            .toString()
}
