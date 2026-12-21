package io.projectmagnest.core.auth.domain

/** What a device in Settings › Devices is (CORE-AUTH-8): a signed-in browser, or a connected extension or app. */
enum class DeviceKind { BROWSER, EXTENSION, APP }
