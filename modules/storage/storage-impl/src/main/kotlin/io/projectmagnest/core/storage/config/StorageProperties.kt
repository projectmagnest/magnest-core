package io.projectmagnest.core.storage.config

import org.springframework.boot.context.properties.ConfigurationProperties
import org.springframework.util.unit.DataSize
import java.nio.file.Path

/**
 * Settings of the storage context.
 *
 * @property mediaDir folder for media files (CORE-START-1). In Docker always `/var/lib/magnest/media`; admins choose
 *   the folder on their disk with MAGNEST_MEDIA_DIR in the settings file, which compose mounts there. Outside Docker
 *   it is set with MAGNEST_STORAGE_MEDIA_DIR.
 * @property databaseDir a folder on the database's disk, to watch its free space too (CORE-IMG-11). Compose mounts the
 *   database's volume read-only at `/var/lib/magnest/db-disk`. Empty or missing: only the media disk is watched.
 * @property lowSpace below this much free space (or [lowSpacePercent], whichever is smaller) users are warned
 * @property lowSpacePercent see [lowSpace]
 * @property fullSpace below this much free space new images are refused (CORE-IMG-12)
 */
@ConfigurationProperties(prefix = "magnest.storage")
data class StorageProperties(
    val mediaDir: Path = Path.of("/var/lib/magnest/media"),
    val databaseDir: Path? = null,
    val lowSpace: DataSize = DataSize.ofGigabytes(DEFAULT_LOW_GB),
    val lowSpacePercent: Int = DEFAULT_LOW_PERCENT,
    val fullSpace: DataSize = DataSize.ofGigabytes(1),
) {
    private companion object {
        const val DEFAULT_LOW_GB = 10L
        const val DEFAULT_LOW_PERCENT = 10
    }
}
