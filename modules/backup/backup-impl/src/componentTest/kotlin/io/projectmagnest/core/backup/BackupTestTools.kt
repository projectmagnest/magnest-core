package io.projectmagnest.core.backup

import io.projectmagnest.core.backup.adapter.outbound.postgres.PostgresConnection
import io.projectmagnest.core.backup.adapter.outbound.postgres.PostgresToolsDatabaseCopier
import io.projectmagnest.core.backup.application.port.DatabaseCopier
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Primary
import org.testcontainers.postgresql.PostgreSQLContainer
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
        ) = PostgresToolsDatabaseCopier(
            dataSource,
            PostgresConnection(
                "localhost",
                PostgreSQLContainer.POSTGRESQL_PORT,
                postgres.databaseName,
                postgres.username,
                postgres.password,
            ),
            listOf("docker", "exec", "-i", "-e", "PGPASSWORD", postgres.containerId),
        )
    }
}
