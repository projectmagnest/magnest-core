package io.projectmagnest.core.app

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.assertions.throwables.shouldThrowAny
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.projectmagnest.core.app.database.DatabaseNewerThanServerException
import io.projectmagnest.core.app.database.DatabaseUpdate
import io.projectmagnest.core.app.database.DatabaseUpdateFailedException
import io.projectmagnest.core.testing.PostgresTestcontainerConfiguration
import org.flywaydb.core.Flyway
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.builder.SpringApplicationBuilder
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.context.annotation.Import
import org.springframework.core.NestedExceptionUtils
import org.testcontainers.postgresql.PostgreSQLContainer
import java.util.UUID
import javax.sql.DataSource

/**
 * Database updates of a new version (CORE-REL-3): all or nothing, versions can be skipped, and an older version refuses
 * a database that a newer one changed. The rules are tested with small test migrations in a schema of their own
 * (db/release-test), the wiring with the real server.
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = ["magnest.installation-type=home"],
)
@Import(PostgresTestcontainerConfiguration::class)
@Tag("CORE-REL-3")
class DatabaseUpdateIntegrationTest(
    @Autowired private val dataSource: DataSource,
    @Autowired private val postgres: PostgreSQLContainer,
) {
    private val builtVersion = System.getProperty("magnest.built-version")
    private val schema = "release_test_" + UUID.randomUUID().toString().replace("-", "")

    @Test
    fun `the server records its version with every database update it applies`() {
        query("SELECT DISTINCT installed_by FROM public.flyway_schema_history") shouldContainExactly
            listOf("magnest $builtVersion")
    }

    @Test
    fun `skipped versions are no problem - every pending update is applied at once`() {
        // given: the database of 0.1.0-alpha.1
        DatabaseUpdate("0.1.0-alpha.1").run(flyway("0.1.0-alpha.1", "v1"))

        // when: 0.1.0-alpha.3 starts, which has the updates of alpha.2 and alpha.3
        DatabaseUpdate("0.1.0-alpha.3").run(flyway("0.1.0-alpha.3", "v1", "v2"))

        // then
        query("SELECT text FROM $schema.notes") shouldContainExactly listOf("kept")
        query(
            "SELECT installed_by FROM $schema.flyway_schema_history WHERE type = 'SQL' ORDER BY installed_rank",
        ) shouldContainExactly
            listOf("magnest 0.1.0-alpha.1", "magnest 0.1.0-alpha.3", "magnest 0.1.0-alpha.3")
    }

    @Test
    fun `when one update fails, none is applied and the version that still works is named`() {
        // given
        DatabaseUpdate("0.1.0-alpha.1").run(flyway("0.1.0-alpha.1", "v1"))

        // when: the first update works, the second fails
        val failure =
            shouldThrow<DatabaseUpdateFailedException> {
                DatabaseUpdate("0.1.0-alpha.2").run(flyway("0.1.0-alpha.2", "v1", "broken"))
            }

        // then: the database is as it was
        failure.workingVersion shouldBe "0.1.0-alpha.1"
        query(
            "SELECT version FROM $schema.flyway_schema_history WHERE type = 'SQL' ORDER BY installed_rank",
        ) shouldContainExactly
            listOf("1")
        query(
            "SELECT column_name FROM information_schema.columns " +
                "WHERE table_schema = '$schema' AND table_name = 'notes' ORDER BY ordinal_position",
        ) shouldContainExactly listOf("id", "text")
    }

    @Test
    fun `an older version refuses a database that a newer one changed, and names the newer one`() {
        // given
        DatabaseUpdate("0.1.0-alpha.3").run(flyway("0.1.0-alpha.3", "v1", "v2"))

        // when
        val failure =
            shouldThrow<DatabaseNewerThanServerException> {
                DatabaseUpdate("0.1.0-alpha.1").run(flyway("0.1.0-alpha.1", "v1"))
            }

        // then
        failure.neededVersion shouldBe "0.1.0-alpha.3"
        query("SELECT count(*) FROM $schema.flyway_schema_history WHERE type = 'SQL'") shouldContainExactly listOf("3")
    }

    @Test
    fun `an older version starts on a newer database that the newer one did not change`() {
        DatabaseUpdate("0.1.0-alpha.2").run(flyway("0.1.0-alpha.2", "v1"))

        DatabaseUpdate("0.1.0-alpha.1").run(flyway("0.1.0-alpha.1", "v1"))
    }

    @Test
    fun `the real server refuses to start on a database changed by a newer version`() {
        execute(
            """
            INSERT INTO public.flyway_schema_history
                (installed_rank, version, description, type, script, checksum, installed_by, execution_time, success)
            SELECT max(installed_rank) + 1, '999912310000', 'from the future', 'SQL', 'V999912310000__future.sql', 0,
                   'magnest 9.9.9', 0, true
            FROM public.flyway_schema_history
            """,
        )
        try {
            val failure =
                shouldThrowAny {
                    SpringApplicationBuilder(MagnestApplication::class.java)
                        .run(
                            "--magnest.installation-type=home",
                            "--server.port=0",
                            "--spring.datasource.url=${postgres.jdbcUrl}",
                            "--spring.datasource.username=${postgres.username}",
                            "--spring.datasource.password=${postgres.password}",
                        ).close()
                }

            val cause = NestedExceptionUtils.getMostSpecificCause(failure)
            (cause as DatabaseNewerThanServerException).neededVersion shouldBe "9.9.9"
        } finally {
            execute("DELETE FROM public.flyway_schema_history WHERE version = '999912310000'")
        }
    }

    /** Flyway as the server configures it, on this test's own schema. */
    private fun flyway(
        version: String,
        vararg locations: String,
    ): Flyway =
        Flyway
            .configure()
            .dataSource(dataSource)
            .schemas(schema)
            .locations(*locations.map { "classpath:db/release-test/$it" }.toTypedArray())
            .group(true)
            .installedBy(DatabaseUpdate.installedBy(version))
            .load()

    private fun query(sql: String): List<String> =
        dataSource.connection.use { connection ->
            connection.createStatement().use { statement ->
                statement.executeQuery(sql).use { rows ->
                    buildList { while (rows.next()) add(rows.getString(1) ?: "NULL") }
                }
            }
        }

    private fun execute(sql: String) {
        dataSource.connection.use { connection -> connection.createStatement().use { it.execute(sql.trimIndent()) } }
    }
}
