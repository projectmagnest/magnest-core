package io.projectmagnest.core.setup.config

import org.springframework.boot.context.properties.ConfigurationProperties
import java.nio.file.Path

/**
 * Settings of the setup context, from the settings file (environment) or application.yml.
 *
 * @property installationType `home` or `public`; required (MAGNEST_INSTALLATION_TYPE).
 * @property dataDir folder for the server's own small files, such as the secret key (MAGNEST_DATA_DIR). Part of
 *   the system backup. In Docker the `magnest-data` volume.
 */
@ConfigurationProperties(prefix = "magnest")
data class SetupProperties(
    val installationType: String? = null,
    val dataDir: Path = Path.of("/var/lib/magnest/data"),
)
