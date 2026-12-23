package io.projectmagnest.core.app

import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.config.YamlMapFactoryBean
import org.springframework.core.io.FileSystemResource
import java.nio.file.Files
import java.nio.file.Path

/**
 * The promises of CORE-START-1 that live in the Compose file, not in the server: they are easy to break with an
 * innocent-looking edit, so they are checked here. (Starting with one command is proven by the E2E tests, which use
 * this file.)
 */
@Tag("CORE-START-1")
class DockerComposeTest {
    private val compose: Map<String, Any?> =
        YamlMapFactoryBean()
            .apply { setResources(FileSystemResource(Path.of("../docker/compose.yaml"))) }
            .`object`
            .orEmpty()

    private fun service(name: String): Map<*, *> = (compose["services"] as Map<*, *>)[name] as Map<*, *>

    @Test
    fun `the database can be reached only by Magnest, not from the network`() {
        val postgres = service("postgres")

        postgres["ports"].shouldBeNull()
        (postgres["networks"] as List<*>).shouldContainExactly("backend")
        ((compose["networks"] as Map<*, *>)["backend"] as Map<*, *>)["internal"] shouldBe true
    }

    @Test
    fun `data survives recreated containers, because it lives in volumes`() {
        (service("postgres")["volumes"] as List<*>) shouldContain "postgres-data:/var/lib/postgresql"
        (service("magnest")["volumes"] as List<*>) shouldContain "magnest-data:/var/lib/magnest/data"
    }

    @Test
    fun `the location of media files can be set in the settings file`() {
        (service("magnest")["volumes"] as List<*>) shouldContain
            "\${MAGNEST_MEDIA_DIR:-magnest-media}:/var/lib/magnest/media"
    }

    @Test
    @Tag("CORE-START-2")
    fun `of the settings only the installation type is required, and Compose explains a missing one`() {
        val environment = service("magnest")["environment"] as Map<*, *>
        val required = environment.values.map(Any?::toString).filter { ":?" in it }

        required.size shouldBe 1
        required.single() shouldContain "MAGNEST_INSTALLATION_TYPE:?Add MAGNEST_INSTALLATION_TYPE=home"
    }

    @Test
    @Tag("CORE-REL-1")
    fun `the image comes from GHCR with the exact version from the settings file, and a missing one is explained`() {
        service("magnest")["image"] shouldBe
            "ghcr.io/projectmagnest/magnest:\${MAGNEST_VERSION:?Add MAGNEST_VERSION=dev to .env next to compose.yaml}"
    }

    @Test
    @Tag("CORE-REL-1")
    fun `the settings file holds the version as one line`() {
        Files.readAllLines(Path.of("../docker/.env.example")).filter { it.startsWith("MAGNEST_VERSION") } shouldBe
            listOf("MAGNEST_VERSION=dev")
    }
}
