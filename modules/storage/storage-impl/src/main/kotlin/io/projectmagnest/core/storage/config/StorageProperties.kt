package io.projectmagnest.core.storage.config

import org.springframework.boot.context.properties.ConfigurationProperties
import java.nio.file.Path

/**
 * Settings of the storage context.
 *
 * @property mediaDir folder for media files (CORE-START-1). In Docker always `/var/lib/magnest/media`; admins choose
 *   the folder on their disk with MAGNEST_MEDIA_DIR in the settings file, which compose mounts there. Outside Docker
 *   it is set with MAGNEST_STORAGE_MEDIA_DIR.
 */
@ConfigurationProperties(prefix = "magnest.storage")
data class StorageProperties(
    val mediaDir: Path = Path.of("/var/lib/magnest/media"),
)
