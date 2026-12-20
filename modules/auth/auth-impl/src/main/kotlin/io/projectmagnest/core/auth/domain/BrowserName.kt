package io.projectmagnest.core.auth.domain

/**
 * A readable name for a signed-in browser, read from its User-Agent (CORE-AUTH-8): "Firefox" on "macOS". Only the
 * common browsers and systems are known; anything else stays `null` and the web app shows "Unknown browser". No
 * location, no version numbers.
 */
data class BrowserName(
    val browser: String?,
    val os: String?,
) {
    companion object {
        // Order matters: Edge and Opera also say "Chrome", Chrome also says "Safari", and so on.
        private val BROWSERS =
            listOf(
                "Edg/" to "Edge",
                "EdgA/" to "Edge",
                "EdgiOS/" to "Edge",
                "OPR/" to "Opera",
                "SamsungBrowser/" to "Samsung Internet",
                "Firefox/" to "Firefox",
                "FxiOS/" to "Firefox",
                "CriOS/" to "Chrome",
                "Chrome/" to "Chrome",
                "Safari/" to "Safari",
            )
        private val SYSTEMS =
            listOf(
                "Android" to "Android",
                "iPhone" to "iOS",
                "iPad" to "iPadOS",
                "CrOS" to "ChromeOS",
                "Windows" to "Windows",
                "Mac OS X" to "macOS",
                "Macintosh" to "macOS",
                "Linux" to "Linux",
            )

        fun fromUserAgent(userAgent: String?): BrowserName {
            if (userAgent.isNullOrBlank()) return BrowserName(null, null)
            return BrowserName(
                browser = BROWSERS.firstOrNull { (marker, _) -> marker in userAgent }?.second,
                os = SYSTEMS.firstOrNull { (marker, _) -> marker in userAgent }?.second,
            )
        }
    }
}
