package io.projectmagnest.core.setup.domain

import io.projectmagnest.core.setup.api.InstallationType

/** Settings that decide how the server protects itself. See CORE-START-2. */
data class InstallationSettings(
    val installationType: InstallationType,
) {
    /**
     * A public server accepts passwords and the setup code only over HTTPS (CORE-START-6). A home server also
     * works over plain HTTP; the admin area then shows a hint.
     */
    val requiresHttps: Boolean get() = installationType == InstallationType.PUBLIC

    /** A public server protects its setup page with a one-time code from the log (CORE-START-4). */
    val requiresSetupCode: Boolean get() = installationType == InstallationType.PUBLIC

    fun refusesConnection(secure: Boolean): Boolean = requiresHttps && !secure

    companion object {
        /**
         * Reads the installation type from the raw setting. There is no default on purpose: a public server
         * must never run without protection because a line was forgotten.
         */
        fun fromSetting(raw: String?): InstallationSettings {
            val value = raw?.trim()?.lowercase()
            val type = value?.let(InstallationType::fromSettingValue) ?: throw InvalidInstallationTypeException(raw)
            return InstallationSettings(type)
        }
    }
}

/** The installation type setting is missing or has an unknown value. The server must not start. */
class InvalidInstallationTypeException(
    val rawValue: String?,
) : IllegalStateException(
        if (rawValue.isNullOrBlank()) {
            "The installation type is not set."
        } else {
            "The installation type '$rawValue' is not valid."
        },
    )
