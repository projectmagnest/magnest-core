package io.projectmagnest.core.backup.config

import org.springframework.boot.context.properties.ConfigurationProperties
import java.nio.file.Path

/**
 * Settings of the backup context.
 *
 * @property copiesDir (MAGNEST_BACKUP_COPIES_DIR) where the copies before an update are kept; in Docker the
 *   `magnest-backups` volume. Not the folder for nightly backups (`MAGNEST_BACKUP_DIR`, 0.1.0-alpha.3).
 * @property postgresToolsPrefix only for tests: a command that runs `pg_dump`, `pg_restore` and `psql` elsewhere,
 *   such as `docker,exec,-i,-e,PGPASSWORD,<container>`. Empty in the image, which has the tools itself.
 */
@ConfigurationProperties(prefix = "magnest.backup")
data class BackupProperties(
    val copiesDir: Path = Path.of("/var/lib/magnest/backups"),
    val postgresToolsPrefix: List<String> = emptyList(),
)
