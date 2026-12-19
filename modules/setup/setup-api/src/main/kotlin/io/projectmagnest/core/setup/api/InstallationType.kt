package io.projectmagnest.core.setup.api

/**
 * How a server is installed, chosen in the settings file before the first start (CORE-START-2).
 * A [PUBLIC] server can be reached from the internet and is protected more strictly.
 */
enum class InstallationType(
    val settingValue: String,
) {
    HOME("home"),
    PUBLIC("public"),
    ;

    companion object {
        fun fromSettingValue(value: String): InstallationType? = entries.firstOrNull { it.settingValue == value }
    }
}
