package io.projectmagnest.core.app

import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.projectmagnest.core.testing.PostgresTestcontainerConfiguration
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.SpringApplication
import org.springframework.boot.builder.SpringApplicationBuilder
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.context.annotation.Import
import org.testcontainers.postgresql.PostgreSQLContainer
import java.io.ByteArrayOutputStream
import java.io.PrintStream
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.TimeUnit
import javax.sql.DataSource
import kotlin.io.path.name

/**
 * The copy before an update with the real server (CORE-UPD-8): `magnest-admin copy-before-update`, and going back
 * (CORE-UPD-6): a server started with the updater's restore request puts the copy back before it updates the
 * database, so it starts although a newer version had changed the database and the keys.
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = ["magnest.installation-type=home"],
)
@Import(PostgresTestcontainerConfiguration::class)
// pg_dump, pg_restore and psql run as separate processes: a test that waits on one fails after this time, with where
// it waited, instead of holding up the build.
@Timeout(value = 5, unit = TimeUnit.MINUTES, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
class UpdateCopyIntegrationTest(
    @Autowired private val dataSource: DataSource,
    @Autowired private val postgres: PostgreSQLContainer,
    @Value("\${magnest.backup.copies-dir}") private val copiesDir: Path,
    @Value("\${magnest.data-dir}") private val dataDir: Path,
) {
    @Test
    @Tag("CORE-UPD-8")
    @Tag("CORE-UPD-6")
    fun `a copy made with the command is put back by the next start after a newer version changed everything`() {
        // given: the admin makes the copy by hand
        copiesDir.toFile().deleteRecursively()
        val secretKey = Files.readString(dataDir.resolve("secret.key"))
        val (exitCode, output) = command("copy-before-update")
        exitCode shouldBe 0
        output shouldContain "Made a copy of the database and the keys"
        val copyId =
            Files
                .list(copiesDir.resolve("before-update"))
                .use { it.toList() }
                .single()
                .name
        output shouldContain "magnest-admin go-back $copyId"

        // and: a newer version changed the database and the keys, then did not start
        execute("CREATE SCHEMA from_the_future; CREATE TABLE from_the_future.tags (id INT)")
        execute(
            """
            INSERT INTO public.flyway_schema_history
                (installed_rank, version, description, type, script, checksum, installed_by, execution_time, success)
            SELECT max(installed_rank) + 1, '999912310000', 'from the future', 'SQL', 'V999912310000__future.sql', 0,
                   'magnest 9.9.9', 0, true
            FROM public.flyway_schema_history
            """,
        )
        Files.writeString(dataDir.resolve("secret.key"), "changed by 9.9.9")
        // the updater asks to go back
        Files.writeString(
            copiesDir.resolve("restore-request.json"),
            """{"copyId":"$copyId","version":"${System.getProperty("magnest.built-version")}"}""",
        )

        // when: this version starts again
        server("--server.port=0").close()

        // then: it started, on the database and keys of the copy
        query("SELECT count(*) FROM public.flyway_schema_history WHERE version = '999912310000'") shouldBe "0"
        query("SELECT count(*) FROM pg_namespace WHERE nspname = 'from_the_future'") shouldBe "0"
        Files.readString(dataDir.resolve("secret.key")) shouldBe secretKey
        Files.exists(copiesDir.resolve("restore-request.json")) shouldBe false
    }

    @Test
    @Tag("CORE-UPD-8")
    fun `the command refuses arguments`() {
        command("copy-before-update", "now").first shouldBe 2
    }

    private fun command(vararg arguments: String): Pair<Int, String> {
        val output = ByteArrayOutputStream()
        val standardOut = System.out
        System.setOut(PrintStream(output, true))
        val exitCode =
            try {
                SpringApplication.exit(
                    server(
                        "--magnest.command=${arguments.first()}",
                        *arguments.drop(1).toTypedArray(),
                        "--server.port=-1",
                    ),
                )
            } finally {
                System.setOut(standardOut)
            }
        return exitCode to output.toString()
    }

    private fun server(vararg arguments: String) =
        SpringApplicationBuilder(MagnestApplication::class.java, PostgresToolsInContainer::class.java)
            .run("--magnest.installation-type=home", *PostgresToolsInContainer.arguments(postgres), *arguments)

    private fun query(sql: String): String =
        dataSource.connection.use { connection ->
            connection.createStatement().use { statement ->
                statement.executeQuery(sql).use { rows -> rows.next().let { rows.getString(1) } }
            }
        }

    private fun execute(sql: String) {
        dataSource.connection.use { connection -> connection.createStatement().use { it.execute(sql.trimIndent()) } }
    }
}
