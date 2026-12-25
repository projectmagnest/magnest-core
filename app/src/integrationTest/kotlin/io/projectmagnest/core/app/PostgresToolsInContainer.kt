package io.projectmagnest.core.app

import io.projectmagnest.core.backup.adapter.outbound.postgres.PostgresConnection
import io.projectmagnest.core.backup.adapter.outbound.postgres.PostgresToolsDatabaseCopier
import io.projectmagnest.core.backup.application.port.DatabaseCopier
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Primary
import org.testcontainers.postgresql.PostgreSQLContainer
import java.io.File
import java.nio.file.Files
import java.nio.file.Path
import javax.sql.DataSource

/**
 * The copy before an update needs PostgreSQL 18's tools, which the image has but the test machines do not: they run
 * inside the test database's container instead. Its id and settings come as `test.postgres.*` properties
 * ([arguments]), so that a server started inside a test (a second start, an admin command) uses them too.
 */
@TestConfiguration(proxyBeanMethods = false)
class PostgresToolsInContainer {
    @Bean
    @Primary
    fun databaseCopierInTestContainer(
        dataSource: DataSource,
        @Value("\${test.postgres.container}") container: String,
        @Value("\${test.postgres.database}") database: String,
        @Value("\${test.postgres.user}") user: String,
        @Value("\${test.postgres.password}") password: String,
    ): DatabaseCopier {
        requireDockerCommand()
        return PostgresToolsDatabaseCopier(
            dataSource,
            PostgresConnection("localhost", PostgreSQLContainer.POSTGRESQL_PORT, database, user, password),
            listOf("docker", "exec", "-i", "-e", "PGPASSWORD", container),
        )
    }

    companion object {
        /** Command-line arguments for a server started inside a test on [postgres]. */
        fun arguments(postgres: PostgreSQLContainer): Array<String> =
            arrayOf(
                "--spring.datasource.url=${postgres.jdbcUrl}",
                "--spring.datasource.username=${postgres.username}",
                "--spring.datasource.password=${postgres.password}",
                "--test.postgres.container=${postgres.containerId}",
                "--test.postgres.database=${postgres.databaseName}",
                "--test.postgres.user=${postgres.username}",
                "--test.postgres.password=${postgres.password}",
            )
    }
}

/** The tools run with `docker exec`: say so plainly when the machine has no Docker command line. */
internal fun requireDockerCommand() {
    val path = System.getenv("PATH").orEmpty().split(File.pathSeparator)
    check(path.any { Files.isExecutable(Path.of(it, "docker")) }) { NO_DOCKER_COMMAND }
}

private const val NO_DOCKER_COMMAND =
    "These tests run pg_dump and pg_restore with docker exec: install the Docker command line (docker-cli)"
