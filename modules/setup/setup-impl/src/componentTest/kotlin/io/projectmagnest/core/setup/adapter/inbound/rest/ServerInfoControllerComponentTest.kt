package io.projectmagnest.core.setup.adapter.inbound.rest

import io.projectmagnest.core.testing.ComponentTest
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.get

@ComponentTest
class ServerInfoControllerComponentTest(
    @Autowired private val mockMvc: MockMvc,
) {
    @Test
    fun `server info is public and returns versions and installation type`() {
        mockMvc.get("/api/v1/server/info").andExpect {
            status { isOk() }
            jsonPath("$.apiVersion") { isNotEmpty() }
            jsonPath("$.serverVersion") { value("dev") }
            jsonPath("$.installationType") { value("home") }
        }
    }

    @Test
    fun `other api endpoints need a signed-in user`() {
        mockMvc.get("/api/v1/unknown").andExpect { status { isUnauthorized() } }
    }
}
