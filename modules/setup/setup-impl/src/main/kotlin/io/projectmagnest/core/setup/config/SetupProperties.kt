package io.projectmagnest.core.setup.config

import org.springframework.boot.context.properties.ConfigurationProperties
import java.nio.file.Path

/**
 * Settings of the setup context, from the settings file (environment) or application.yml.
 *
 * @property installationType `home` or `public`; required (MAGNEST_INSTALLATION_TYPE).
 * @property dataDir folder for the server's own small files, such as the secret key (MAGNEST_DATA_DIR). Part of
 *   the system backup. In Docker the `magnest-data` volume.
 * @property replaceLostSecretKey (MAGNEST_REPLACE_LOST_SECRET_KEY) only for a secret key that is lost for good: lets
 *   the server start with a new key (or the one in the data folder) although the database belongs to another one.
 *   Values encrypted with the old key stay unreadable. Remove it after that start.
 * @property replaceLostIdentity (MAGNEST_REPLACE_LOST_IDENTITY) only for an identity key that is lost for good: lets
 *   the server start with a new identity (or the one in the data folder). Every app and extension is signed out and
 *   has to be connected again (EXT-CONN-4). Remove it after that start.
 */
@ConfigurationProperties(prefix = "magnest")
data class SetupProperties(
    val installationType: String? = null,
    val dataDir: Path = Path.of("/var/lib/magnest/data"),
    val replaceLostSecretKey: Boolean = false,
    val replaceLostIdentity: Boolean = false,
)
