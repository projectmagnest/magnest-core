package io.projectmagnest.core.app

import io.kotest.assertions.throwables.shouldThrowAny
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.springframework.boot.builder.SpringApplicationBuilder
import org.springframework.context.support.GenericApplicationContext
import org.springframework.core.NestedExceptionUtils
import javax.sql.DataSource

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

    @Test
    fun `the installation type is checked before any bean uses the database`() {
        val failure =
            shouldThrowAny {
                SpringApplicationBuilder(MagnestApplication::class.java)
                    .properties(
                        "magnest.installation-type=",
                        "server.port=0",
                        "spring.datasource.url=jdbc:postgresql://localhost:1/none",
                    ).initializers({ context ->
                        // Registered before everything else, so it is the first bean created: it opens a connection.
                        (context as GenericApplicationContext).registerBean("earlyDatabaseUser", Any::class.java, {
                            context.getBean(DataSource::class.java).connection.use { Any() }
                        })
                    })
                    .run()
                    .close()
            }

        NestedExceptionUtils.getMostSpecificCause(failure).javaClass.simpleName shouldBe
            "InvalidInstallationTypeException"
    }
}
