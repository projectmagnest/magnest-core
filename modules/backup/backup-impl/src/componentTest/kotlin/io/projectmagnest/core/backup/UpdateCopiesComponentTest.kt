package io.projectmagnest.core.backup

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain
import io.projectmagnest.core.backup.api.RestoreBeforeStart
import io.projectmagnest.core.backup.api.UpdateCopies
import io.projectmagnest.core.backup.application.port.DatabaseCopier
import io.projectmagnest.core.backup.domain.RestoreRefusedException
import io.projectmagnest.core.testing.ComponentTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Value
import org.springframework.context.annotation.Import
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.context.TestPropertySource
import org.testcontainers.postgresql.PostgreSQLContainer
import java.io.IOException
import java.io.OutputStream
import java.nio.file.Files
import java.nio.file.Path
import java.time.Duration
import java.util.concurrent.TimeUnit
import javax.sql.DataSource

/**
 * The copy before an update with the real PostgreSQL tools: made while the database is in use, and put back over a
 * database that a "newer version" changed (new schema, changed table, new Flyway row), in one transaction.
 */
@ComponentTest
@Import(BackupTestTools::class)
// Folders of its own: the shared component-test data folder holds the real secret key other modules' tests read
// while this test writes and replaces the folder.
@TestPropertySource(
    properties = [
        "magnest.backup.copies-dir=\${java.io.tmpdir}/magnest-component-test-backup/backups",
        "magnest.data-dir=\${java.io.tmpdir}/magnest-component-test-backup/data",
    ],
)
@Tag("CORE-UPD-6")
@Tag("CORE-UPD-8")
// The tools run as separate processes: a test that waits on one fails after this time, with where it waited.
@Timeout(value = 5, unit = TimeUnit.MINUTES, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
class UpdateCopiesComponentTest(
    @Autowired private val copies: UpdateCopies,
    @Autowired private val restore: RestoreBeforeStart,
    @Autowired private val database: DatabaseCopier,
    @Autowired private val dataSource: DataSource,
    @Autowired private val postgres: PostgreSQLContainer,
    @Value("\${magnest.backup.copies-dir}") private val copiesDir: Path,
    @Value("\${magnest.data-dir}") private val dataDir: Path,
) {
    private val jdbc = JdbcTemplate(dataSource)

    @BeforeEach
    fun prepare() {
        copiesDir.toFile().deleteRecursively()
        Files.createDirectories(dataDir)
        Files.writeString(dataDir.resolve("secret.key"), "secret of 0.1.0")
        jdbc.execute("DROP SCHEMA IF EXISTS library CASCADE; DROP SCHEMA IF EXISTS tags CASCADE")
        jdbc.execute("CREATE SCHEMA library; CREATE TABLE library.item (id INT PRIMARY KEY, name TEXT NOT NULL)")
        jdbc.execute("INSERT INTO library.item VALUES (1, 'sunset'), (2, 'cat')")
    }

    @Test
    fun `puts back the database and the keys that a newer version changed`() {
        val copy = copies.make()
        copy.version shouldBe "dev"
        copies.list().map { it.id } shouldBe listOf(copy.id)

        // What a newer version does on its start.
        jdbc.execute("CREATE SCHEMA tags; CREATE TABLE tags.tag (id INT)")
        jdbc.execute("ALTER TABLE library.item ADD COLUMN tag_id INT; DELETE FROM library.item WHERE id = 2")
        Files.writeString(dataDir.resolve("secret.key"), "secret of 0.2.0")
        Files.writeString(copiesDir.resolve("restore-request.json"), """{"copyId":"${copy.id}","version":"dev"}""")

        restore.restoreIfRequested()?.id shouldBe copy.id

        jdbc.queryForList("SELECT name FROM library.item ORDER BY id", String::class.java) shouldBe
            listOf("sunset", "cat")
        columns("library", "item") shouldBe listOf("id", "name")
        schemaExists("tags") shouldBe false
        Files.readString(dataDir.resolve("secret.key")) shouldBe "secret of 0.1.0"
        Files.exists(copiesDir.resolve("restore-request.json")) shouldBe false
        restore.restoreIfRequested() shouldBe null
    }

    @Test
    fun `a copy that cannot be read back leaves the database as it was`() {
        val copy = copies.make()
        jdbc.execute("CREATE SCHEMA tags")
        // Damage the dump but keep its manifest's checksum check out of the way: go through the copier directly.
        shouldThrow<java.io.IOException> { database.replaceWith("not a dump".byteInputStream()) }

        schemaExists("tags") shouldBe true
        jdbc.queryForList("SELECT name FROM library.item ORDER BY id", String::class.java) shouldBe
            listOf("sunset", "cat")
        copies.list() shouldHaveSize 1
        copy shouldNotBe null
    }

    @Test
    fun `going back does not wait without end for a table another connection holds, and changes nothing`() {
        val copy = copies.make()
        val dump = Files.readAllBytes(copiesDir.resolve("before-update").resolve(copy.id).resolve("database.dump"))
        val shortWait = BackupTestTools.copierIn(postgres, dataSource, Duration.ofSeconds(2))

        val failure =
            whileLocked("ACCESS SHARE") { shouldThrow<IOException> { shortWait.replaceWith(dump.inputStream()) } }

        failure.message shouldContain "lock timeout"
        jdbc.queryForList("SELECT name FROM library.item ORDER BY id", String::class.java) shouldBe
            listOf("sunset", "cat")
    }

    @Test
    fun `the copy does not wait without end for a table another connection holds`() {
        val shortWait = BackupTestTools.copierIn(postgres, dataSource, Duration.ofSeconds(2))

        val failure = whileLocked("ACCESS EXCLUSIVE") { shouldThrow<IOException> { shortWait.dump(nowhere()) } }

        failure.message shouldContain "LOCK TABLE"
    }

    @Test
    fun `refuses a request for a copy that is not there and keeps the request`() {
        Files.createDirectories(copiesDir)
        Files.writeString(
            copiesDir.resolve("restore-request.json"),
            """{"copyId":"20261225T120000Z_dev","version":"dev"}""",
        )

        shouldThrow<RestoreRefusedException> { restore.restoreIfRequested() }
        Files.exists(copiesDir.resolve("restore-request.json")) shouldBe true
        Files.delete(copiesDir.resolve("restore-request.json"))
    }

    /** Runs [block] while another connection holds a [mode] lock on `library.item` in an open transaction. */
    private fun <T> whileLocked(
        mode: String,
        block: () -> T,
    ): T =
        dataSource.connection.use { other ->
            other.autoCommit = false
            other.createStatement().use { it.execute("LOCK TABLE library.item IN $mode MODE") }
            try {
                block()
            } finally {
                other.rollback()
            }
        }

    private fun nowhere() = OutputStream.nullOutputStream()

    private fun columns(
        schema: String,
        table: String,
    ) = jdbc.queryForList(
        "SELECT column_name FROM information_schema.columns WHERE table_schema = ? AND table_name = ? ORDER BY ordinal_position",
        String::class.java,
        schema,
        table,
    )

    private fun schemaExists(name: String) =
        jdbc.queryForObject("SELECT count(*) FROM pg_namespace WHERE nspname = ?", Int::class.java, name) == 1
}
