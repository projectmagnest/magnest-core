package io.projectmagnest.core.backup.adapter.outbound.postgres

import io.projectmagnest.core.backup.application.port.DatabaseCopier
import org.springframework.jdbc.core.JdbcTemplate
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.time.Duration
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import javax.sql.DataSource

/**
 * The database copy with PostgreSQL's own tools (in the image: `postgresql18-client`):
 * - `pg_dump --format=custom` writes a consistent snapshot while the server keeps running.
 * - Putting it back pipes `pg_restore --file=-` (the copy as SQL) into `psql` inside one transaction, after
 *   statements that drop every schema this database user owns and the tables in `public` (Flyway's history). Dropping
 *   and restoring are therefore one transaction, committed only when the whole copy went through: if anything fails,
 *   the database stays as it was.
 *
 * Both wait at most [lockWait] for a table lock that another connection holds (`--lock-wait-timeout`, `lock_timeout`)
 * and then fail with PostgreSQL's reason, instead of waiting without end: the update is refused, or going back fails
 * and is reported, both with the database unchanged.
 *
 * Every stream of a running tool is read or written in a thread of its own ([streams]), never in the shared
 * `ForkJoinPool.commonPool`: those reads block for as long as the tool runs, and putting back needs four at once, more
 * than the common pool has threads on a machine with 4 CPUs. There the feed into `pg_restore` never started, and
 * putting back waited without end.
 *
 * The tools are started with fixed arguments, never through a shell. [commandPrefix] runs them elsewhere: tests use
 * `docker exec -i <container>` because the test machines have no PostgreSQL 18 tools.
 */
class PostgresToolsDatabaseCopier(
    dataSource: DataSource,
    private val connection: PostgresConnection,
    private val commandPrefix: List<String> = emptyList(),
    private val lockWait: Duration = DEFAULT_LOCK_WAIT,
) : DatabaseCopier {
    private val jdbc = JdbcTemplate(dataSource)
    private val streams: ExecutorService =
        Executors.newThreadPerTaskExecutor(
            Thread
                .ofPlatform()
                .daemon()
                .name("postgres-tools-", 0)
                .factory(),
        )

    override fun sizeBytes(): Long =
        jdbc.queryForObject("SELECT pg_database_size(current_database())", Long::class.java) ?: 0

    override fun newestUpdate(): String? {
        val exists =
            jdbc.queryForObject("SELECT to_regclass('public.flyway_schema_history') IS NOT NULL", Boolean::class.java)
        if (exists != true) return null
        return jdbc
            .queryForList(
                "SELECT version FROM public.flyway_schema_history WHERE success AND version IS NOT NULL " +
                    "ORDER BY installed_rank DESC LIMIT 1",
                String::class.java,
            ).firstOrNull()
    }

    override fun dump(target: OutputStream) {
        val dump =
            start(
                "pg_dump",
                "--format=custom",
                "--no-owner",
                "--no-privileges",
                "--lock-wait-timeout=${lockWait.toMillis()}ms",
                dbname(),
            )
        dump.outputStream.close()
        val errors = drain(dump.errorStream)
        try {
            dump.inputStream.use { it.transferTo(target) }
        } catch (e: IOException) {
            dump.destroy()
            throw e
        }
        finish(dump, "pg_dump", errors)
    }

    override fun replaceWith(source: InputStream) {
        val drops = dropStatements()
        val psql = start("psql", "--no-psqlrc", "--quiet", "--set=ON_ERROR_STOP=1", dbname())
        val restore = start("pg_restore", "--no-owner", "--no-privileges", "--file=-")
        val psqlErrors = drain(psql.errorStream)
        val psqlOutput = drain(psql.inputStream)
        val restoreErrors = drain(restore.errorStream)
        val feed = CompletableFuture.runAsync({ restore.outputStream.use { source.transferTo(it) } }, streams)
        try {
            psql.outputStream.use { input ->
                input.write("BEGIN;\nSET LOCAL lock_timeout = '${lockWait.toMillis()}ms';\n$drops".toByteArray())
                restore.inputStream.use { it.transferTo(input) }
                feed.join()
                // COMMIT only after pg_restore has written the whole copy: when it fails, psql's input ends without
                // it, and PostgreSQL rolls everything back, the drops included.
                finish(restore, "pg_restore", restoreErrors)
                input.write("COMMIT;\n".toByteArray())
            }
        } catch (e: IOException) {
            restore.destroy()
            psql.waitFor(ERROR_WAIT_SECONDS, TimeUnit.SECONDS)
            psql.destroy()
            val reason = psqlErrors.completeOnTimeout("", ERROR_WAIT_SECONDS, TimeUnit.SECONDS).join().trim()
            throw IOException("Putting back the database failed: ${reason.ifEmpty { e.message }}", e)
        }
        psqlOutput.join()
        finish(psql, "psql", psqlErrors)
    }

    private fun dbname() = "--dbname=${connection.connectionString()}"

    /** Everything a newer version may have created: the schemas of this user, and the tables in `public`. */
    private fun dropStatements(): String {
        val schemas =
            jdbc.queryForList(
                "SELECT n.nspname FROM pg_namespace n JOIN pg_roles r ON r.oid = n.nspowner " +
                    "WHERE r.rolname = current_user AND n.nspname <> 'public' AND n.nspname <> 'information_schema' " +
                    "AND n.nspname NOT LIKE 'pg\\_%'",
                String::class.java,
            )
        val publicTables =
            jdbc.queryForList(
                "SELECT c.relname FROM pg_class c JOIN pg_namespace n ON n.oid = c.relnamespace " +
                    "WHERE n.nspname = 'public' AND c.relkind IN ('r', 'p')",
                String::class.java,
            )
        return buildString {
            schemas.filterNotNull().forEach { append("DROP SCHEMA IF EXISTS ${identifier(it)} CASCADE;\n") }
            publicTables.filterNotNull().forEach { append("DROP TABLE IF EXISTS public.${identifier(it)} CASCADE;\n") }
        }
    }

    private fun identifier(name: String) = "\"" + name.replace("\"", "\"\"") + "\""

    private fun start(vararg arguments: String): Process =
        ProcessBuilder(commandPrefix + arguments)
            .also { it.environment()["PGPASSWORD"] = connection.password }
            .start()

    private fun drain(stream: InputStream): CompletableFuture<String> =
        CompletableFuture.supplyAsync({ stream.use { String(it.readAllBytes()).takeLast(MAX_ERROR_LENGTH) } }, streams)

    private fun finish(
        process: Process,
        name: String,
        errors: CompletableFuture<String>,
    ) {
        if (!process.waitFor(TIMEOUT_MINUTES, TimeUnit.MINUTES)) {
            process.destroyForcibly()
            throw IOException("$name did not finish within $TIMEOUT_MINUTES minutes")
        }
        val exit = process.exitValue()
        if (exit != 0) throw IOException("$name failed (exit code $exit): ${errors.join().trim()}")
    }

    private companion object {
        const val MAX_ERROR_LENGTH = 2000
        const val TIMEOUT_MINUTES = 60L
        const val ERROR_WAIT_SECONDS = 10L
        val DEFAULT_LOCK_WAIT: Duration = Duration.ofMinutes(1)
    }
}
