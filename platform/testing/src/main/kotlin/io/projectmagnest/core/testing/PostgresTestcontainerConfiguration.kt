package io.projectmagnest.core.testing

import org.springframework.boot.test.context.TestConfiguration
import org.springframework.boot.testcontainers.service.connection.ServiceConnection
import org.springframework.context.annotation.Bean
import org.testcontainers.postgresql.PostgreSQLContainer
import org.testcontainers.utility.DockerImageName

/**
 * PostgreSQL in Docker for component and integration tests. Spring Boot connects the DataSource to it
 * through [ServiceConnection]. One container per Spring test context; contexts are cached between tests.
 */
@TestConfiguration(proxyBeanMethods = false)
class PostgresTestcontainerConfiguration {
    @Bean
    @ServiceConnection
    fun postgres(): PostgreSQLContainer = PostgreSQLContainer(DockerImageName.parse(POSTGRES_IMAGE))

    companion object {
        /** Keep equal to `postgres-image` in gradle/libs.versions.toml and docker/compose.yaml. */
        const val POSTGRES_IMAGE = "postgres:18-alpine"
    }
}
