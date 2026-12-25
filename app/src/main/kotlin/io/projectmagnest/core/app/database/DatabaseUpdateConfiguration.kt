package io.projectmagnest.core.app.database

import io.projectmagnest.core.app.command.AdminCommandLine
import io.projectmagnest.core.backup.api.RestoreBeforeStart
import org.springframework.beans.factory.ObjectProvider
import org.springframework.boot.flyway.autoconfigure.FlywayConfigurationCustomizer
import org.springframework.boot.flyway.autoconfigure.FlywayMigrationStrategy
import org.springframework.boot.info.BuildProperties
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.core.env.Environment

/** How the server updates its database on start, see [DatabaseUpdate] and app/docs/database-updates.md. */
@Configuration(proxyBeanMethods = false)
class DatabaseUpdateConfiguration {
    @Bean
    fun databaseUpdate(
        buildProperties: ObjectProvider<BuildProperties>,
        restore: RestoreBeforeStart,
        environment: Environment,
    ): DatabaseUpdate =
        DatabaseUpdate(
            buildProperties.ifAvailable?.version ?: "dev",
            restore,
            restoreBeforeStart = !environment.containsProperty(AdminCommandLine.PROPERTY),
        )

    /** All pending migrations in one transaction, each recorded with the version that applied it. */
    @Bean
    fun databaseUpdateFlywayCustomizer(update: DatabaseUpdate): FlywayConfigurationCustomizer =
        FlywayConfigurationCustomizer { configuration ->
            configuration.group(true).installedBy(DatabaseUpdate.installedBy(update.serverVersion))
        }

    @Bean
    fun databaseUpdateStrategy(update: DatabaseUpdate): FlywayMigrationStrategy = FlywayMigrationStrategy(update::run)
}
