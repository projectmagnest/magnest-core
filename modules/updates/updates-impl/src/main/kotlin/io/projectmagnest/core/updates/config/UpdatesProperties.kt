package io.projectmagnest.core.updates.config

import org.springframework.boot.context.properties.ConfigurationProperties
import java.nio.file.Path

/**
 * Settings of the updates context.
 *
 * @property updaterUrl (MAGNEST_UPDATER_URL) the updater on the internal network, `http://updater:8081` in
 *   compose.yaml. Empty: no updater, update by hand (CORE-UPD-7).
 * @property updaterKeyFile (MAGNEST_UPDATER_KEY_FILE) the key the updater creates, in the volume both mount.
 * @property releasesUrl the public list of releases. Only tests point it elsewhere.
 */
@ConfigurationProperties(prefix = "magnest.updates")
data class UpdatesProperties(
    val updaterUrl: String? = null,
    val updaterKeyFile: Path = Path.of("/var/lib/magnest/updater/key"),
    val releasesUrl: String = "https://api.github.com/repos/projectmagnest/magnest-core/releases?per_page=100",
)
