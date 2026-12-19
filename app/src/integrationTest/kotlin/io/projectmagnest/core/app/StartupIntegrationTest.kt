package io.projectmagnest.core.app

import io.kotest.assertions.throwables.shouldThrowAny
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.springframework.boot.builder.SpringApplicationBuilder
import org.springframework.core.NestedExceptionUtils

@Tag("CORE-START-2")
class StartupIntegrationTest {
    @Test
    fun `the server does not start without an installation type`() {
        val failure =
            shouldThrowAny {
                SpringApplicationBuilder(MagnestApplication::class.java)
                    .properties(
                        "magnest.installation-type=",
                        "server.port=0",
                        // The check must fail before the database is needed.
                        "spring.datasource.url=jdbc:postgresql://localhost:1/none",
                    ).run()
                    .close()
            }

        NestedExceptionUtils.getMostSpecificCause(failure).javaClass.simpleName shouldBe
            "InvalidInstallationTypeException"
    }
}
