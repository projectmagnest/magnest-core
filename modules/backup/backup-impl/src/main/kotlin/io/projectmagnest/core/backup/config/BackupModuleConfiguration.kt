package io.projectmagnest.core.backup.config

import io.projectmagnest.core.backup.adapter.inbound.facade.UpdateCopiesAdapter
import io.projectmagnest.core.backup.adapter.outbound.buildinfo.BuildInfoVersion
import io.projectmagnest.core.backup.adapter.outbound.file.FileCopyStore
import io.projectmagnest.core.backup.adapter.outbound.file.ZipDataFolder
import io.projectmagnest.core.backup.adapter.outbound.postgres.PostgresConnection
import io.projectmagnest.core.backup.adapter.outbound.postgres.PostgresToolsDatabaseCopier
import io.projectmagnest.core.backup.api.UpdateCopies
import io.projectmagnest.core.backup.application.port.CopyStore
import io.projectmagnest.core.backup.application.port.DataFolder
import io.projectmagnest.core.backup.application.port.DatabaseCopier
import io.projectmagnest.core.backup.application.usecase.MakeUpdateCopyUseCase
import io.projectmagnest.core.backup.application.usecase.RestoreRequestedCopyUseCase
import org.springframework.beans.factory.ObjectProvider
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.boot.info.BuildProperties
import org.springframework.boot.jdbc.autoconfigure.JdbcConnectionDetails
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import java.nio.file.Path
import java.time.Clock
import javax.sql.DataSource

/**
 * The backup context: in 0.1.0-alpha.2 only the copy before an update (CORE-UPD-8); nightly backups follow in
 * 0.1.0-alpha.3. See modules/backup/docs/index.md.
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(BackupProperties::class)
class BackupModuleConfiguration {
    @Bean
    fun backupDatabaseCopier(
        dataSource: DataSource,
        connectionDetails: JdbcConnectionDetails,
        properties: BackupProperties,
    ): DatabaseCopier =
        PostgresToolsDatabaseCopier(
            dataSource,
            PostgresConnection.fromJdbc(
                connectionDetails.jdbcUrl,
                connectionDetails.username ?: "",
                connectionDetails.password ?: "",
            ),
            properties.postgresToolsPrefix,
        )

    @Bean
    fun backupDataFolder(
        @Value("\${magnest.data-dir:/var/lib/magnest/data}") dataDir: Path,
    ): DataFolder = ZipDataFolder(dataDir)

    @Bean
    fun backupCopyStore(properties: BackupProperties): CopyStore = FileCopyStore(properties.copiesDir)

    @Bean
    fun backupServerVersion(buildProperties: ObjectProvider<BuildProperties>): BackupServerVersion =
        BackupServerVersion(BuildInfoVersion.of(buildProperties))

    @Bean
    fun makeUpdateCopyUseCase(
        database: DatabaseCopier,
        dataFolder: DataFolder,
        store: CopyStore,
        clock: Clock,
        version: BackupServerVersion,
    ) = MakeUpdateCopyUseCase(
        database,
        dataFolder,
        store,
        clock,
        version.value,
        UpdateCopies.KEEP,
    )

    @Bean
    fun restoreRequestedCopyUseCase(
        database: DatabaseCopier,
        dataFolder: DataFolder,
        store: CopyStore,
        version: BackupServerVersion,
    ) = RestoreRequestedCopyUseCase(database, dataFolder, store, version.value)

    @Bean
    fun updateCopiesAdapter(
        make: MakeUpdateCopyUseCase,
        restore: RestoreRequestedCopyUseCase,
        store: CopyStore,
    ) = UpdateCopiesAdapter(make, restore, store)
}

/** This server's version, the one that makes and may put back copies. */
data class BackupServerVersion(
    val value: String,
)
