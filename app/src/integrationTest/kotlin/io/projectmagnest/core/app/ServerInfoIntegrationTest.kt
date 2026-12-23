package io.projectmagnest.core.app

import com.atlassian.oai.validator.OpenApiInteractionValidator
import com.atlassian.oai.validator.model.Request
import com.atlassian.oai.validator.model.SimpleResponse
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.projectmagnest.core.testing.PostgresTestcontainerConfiguration
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.context.annotation.Import
import org.springframework.web.client.RestClient
import org.springframework.web.client.toEntity
import java.nio.file.Path

/**
 * Integration test: the whole server over real HTTP, with PostgreSQL in Docker.
 * Responses are also checked against the published OpenAPI description (contract test).
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = ["magnest.installation-type=public"],
)
@Import(PostgresTestcontainerConfiguration::class)
class ServerInfoIntegrationTest(
    @LocalServerPort private val port: Int,
) {
    private val client = RestClient.create("http://localhost:$port")

    @Test
    @Tag("CORE-START-2")
    fun `server info answers without sign-in and matches the API description`() {
        // when
        val response =
            client
                .get()
                .uri("/api/v1/server/info")
                .retrieve()
                .toEntity<String>()

        // then
        response.statusCode.value() shouldBe 200
        val report =
            contractValidator.validateResponse(
                "/api/v1/server/info",
                Request.Method.GET,
                SimpleResponse.Builder
                    .status(response.statusCode.value())
                    .withContentType(response.headers.contentType.toString())
                    .withBody(response.body)
                    .build(),
            )
        report.messages shouldBe emptyList()
        response.body!!.contains("\"installationType\":\"public\"") shouldBe true
    }

    @Test
    @Tag("CORE-REL-2")
    fun `server info names the version the server was built with`() {
        val body =
            client
                .get()
                .uri("/api/v1/server/info")
                .retrieve()
                .body(String::class.java)!!

        body shouldContain "\"serverVersion\":\"${System.getProperty("magnest.built-version")}\""
    }

    @Test
    fun `api endpoints other than public ones need sign-in`() {
        val status =
            client
                .get()
                .uri("/api/v1/anything")
                .exchange { _, response -> response.statusCode.value() }

        status shouldBe 401
    }

    @Test
    @Tag("CORE-START-6")
    fun `forwarded headers from an untrusted address are ignored`() {
        // No magnest.trusted-proxies here: a client that claims HTTPS is not believed.
        val status = ApiClient(port, mapOf("X-Forwarded-Proto" to "https")).get("/api/v1/setup")

        status.body.contains("\"httpsRequired\":true") shouldBe true
    }

    @Test
    fun `health is up`() {
        val status =
            client
                .get()
                .uri("/actuator/health")
                .exchange { _, response -> response.statusCode.value() }

        status shouldBe 200
    }

    companion object {
        /** Bundled description from :api-spec, passed in by Gradle (magnest.openapi.spec). */
        val contractValidator: OpenApiInteractionValidator =
            OpenApiInteractionValidator
                .createForSpecificationUrl(Path.of(System.getProperty("magnest.openapi.spec")).toUri().toString())
                .build()
    }
}
