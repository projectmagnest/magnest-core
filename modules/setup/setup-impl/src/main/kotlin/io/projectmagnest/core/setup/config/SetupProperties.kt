package io.projectmagnest.core.setup.config

import org.springframework.boot.context.properties.ConfigurationProperties

/**
 * Settings of the setup context, from the settings file (environment) or application.yml.
 *
 * @property installationType `home` or `public`; required (MAGNEST_INSTALLATION_TYPE).
 */
@ConfigurationProperties(prefix = "magnest")
data class SetupProperties(
    val installationType: String? = null,
)
