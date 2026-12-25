package io.projectmagnest.core.backup

import io.projectmagnest.core.backup.adapter.outbound.postgres.PostgresConnection
import io.projectmagnest.core.backup.adapter.outbound.postgres.PostgresToolsDatabaseCopier
import io.projectmagnest.core.backup.application.port.DatabaseCopier
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Primary
import org.testcontainers.postgresql.PostgreSQLContainer
import java.io.File
import java.nio.file.Files
import java.nio.file.Path
import java.time.Duration
import javax.sql.DataSource

/**
 * The test machines have no PostgreSQL 18 tools: pg_dump, pg_restore and psql run inside the test database's own
 * container (`docker exec`), which is what `magnest.backup.postgres-tools-prefix` is for.
 */
@TestConfiguration(proxyBeanMethods = false)
class BackupTestTools {
    @Bean
    @Primary
    fun testDatabaseCopier(
        dataSource: DataSource,
        postgres: PostgreSQLContainer,
    ): DatabaseCopier = copierIn(postgres, dataSource)

    companion object {
        fun copierIn(
            postgres: PostgreSQLContainer,
            dataSource: DataSource,
            lockWait: Duration = Duration.ofMinutes(1),
        ): DatabaseCopier {
            requireDockerCommand()
            return PostgresToolsDatabaseCopier(
                dataSource,
                PostgresConnection(
                    "localhost",
                    PostgreSQLContainer.POSTGRESQL_PORT,
                    postgres.databaseName,
                    postgres.username,
                    postgres.password,
                ),
                listOf("docker", "exec", "-i", "-e", "PGPASSWORD", postgres.containerId),
                lockWait,
            )
        }
    }
}

/** The tools run with `docker exec`: say so plainly when the machine has no Docker command line. */
internal fun requireDockerCommand() {
    val path = System.getenv("PATH").orEmpty().split(File.pathSeparator)
    check(path.any { Files.isExecutable(Path.of(it, "docker")) }) { NO_DOCKER_COMMAND }
}

private const val NO_DOCKER_COMMAND =
    "These tests run pg_dump and pg_restore with docker exec: install the Docker command line (docker-cli)"
