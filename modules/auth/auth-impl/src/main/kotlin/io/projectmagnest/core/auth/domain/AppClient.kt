package io.projectmagnest.core.auth.domain

import java.net.URI

/**
 * An app or extension that may connect (CORE-AUTH-7). Self-hosted servers have no registration of clients, so the
 * server knows a fixed list. All are public clients: no secret, PKCE with S256 required.
 */
enum class AppClient(
    val id: String,
    val kind: AppKind,
    /** Platform (lower case, as the app sends it) → the name shown on the connect page and in Devices. */
    val platforms: Map<String, String>,
) {
    BROWSER_EXTENSION(
        id = "magnest-browser-extension",
        kind = AppKind.EXTENSION,
        platforms = mapOf("chrome" to "Magnest for Chrome", "edge" to "Magnest for Edge"),
    ),
    ;

    fun nameOn(platform: String): String? = platforms[platform]

    /**
     * Any extension id is accepted (anyone may build an extension that asks; the connect page, which names the app and
     * needs the user's confirmation, is the protection): `https://<32 letters a-p>.chromiumapp.org/…`, the address
     * `chrome.identity.launchWebAuthFlow` gives Chrome and Edge extensions.
     */
    fun allowsRedirectUri(redirectUri: String): Boolean {
        val uri =
            redirectUri.takeIf { it.length <= MAX_REDIRECT_URI_LENGTH }?.let {
                runCatching {
                    URI(
                        it,
                    )
                }.getOrNull()
            }
        return uri != null &&
            uri.scheme == "https" &&
            uri.rawUserInfo == null &&
            uri.port == -1 &&
            uri.rawFragment == null &&
            uri.host?.let(CHROMIUM_APP_HOST::matches) == true
    }

    companion object {
        const val MAX_REDIRECT_URI_LENGTH = 512
        private val CHROMIUM_APP_HOST = Regex("^[a-p]{32}\\.chromiumapp\\.org$")

        fun byId(id: String): AppClient? = entries.firstOrNull { it.id == id }
    }
}

enum class AppKind { EXTENSION, APP }
