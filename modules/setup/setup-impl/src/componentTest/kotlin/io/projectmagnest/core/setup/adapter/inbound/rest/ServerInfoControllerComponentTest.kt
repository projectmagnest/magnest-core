package io.projectmagnest.core.setup.adapter.inbound.rest

import com.jayway.jsonpath.JsonPath
import io.kotest.matchers.shouldBe
import io.projectmagnest.core.testing.ComponentTest
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpHeaders
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.get
import org.springframework.test.web.servlet.post
import java.security.KeyFactory
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.util.Base64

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
            jsonPath("$.setupOpen") { value(true) }
            jsonPath("$.httpsRequired") { value(false) }
            jsonPath("$.identity.algorithm") { value("ed25519") }
        }
    }

    @Test
    fun `other api endpoints need a signed-in user`() {
        mockMvc.get("/api/v1/unknown").andExpect { status { isUnauthorized() } }
    }

    @Test
    @Tag("EXT-CONN-4")
    fun `the identity proof verifies with the key from server info, needs no CSRF token and is not cached`() {
        // given
        val info =
            mockMvc
                .get("/api/v1/server/info")
                .andReturn()
                .response.contentAsString
        val publicKey = JsonPath.read<String>(info, "$.identity.publicKey")
        val nonce = Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(32) { (it * 7).toByte() })

        // when
        val response =
            mockMvc
                .post("/api/v1/server/identity-proof") {
                    contentType = MediaType.APPLICATION_JSON
                    header(HttpHeaders.ORIGIN, "chrome-extension://abcdefghijklmnopabcdefghijklmnop")
                    content = """{"nonce":"$nonce"}"""
                }.andExpect {
                    status { isOk() }
                    header { string(HttpHeaders.CACHE_CONTROL, "no-store") }
                }.andReturn()
                .response

        // then
        val signature = Base64.getUrlDecoder().decode(JsonPath.read<String>(response.contentAsString, "$.signature"))
        JsonPath.read<String>(response.contentAsString, "$.publicKey") shouldBe publicKey
        val x509 = Base64.getDecoder().decode("MCowBQYDK2VwAyEA") + Base64.getUrlDecoder().decode(publicKey)
        Signature.getInstance("Ed25519").run {
            initVerify(KeyFactory.getInstance("Ed25519").generatePublic(X509EncodedKeySpec(x509)))
            update("magnest-identity-v1\n$nonce".toByteArray())
            verify(signature)
        } shouldBe true
    }

    @Test
    @Tag("EXT-CONN-4")
    fun `a malformed nonce is refused`() {
        mockMvc
            .post("/api/v1/server/identity-proof") {
                contentType = MediaType.APPLICATION_JSON
                content = """{"nonce":"short"}"""
            }.andExpect {
                status { isBadRequest() }
                jsonPath("$.code") { value("setup.nonce-invalid") }
            }
    }
}
