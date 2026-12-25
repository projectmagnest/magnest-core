package io.projectmagnest.core.auth.domain

import io.projectmagnest.core.auth.api.AppScope
import java.net.URI

/**
 * An app or extension that may connect (CORE-AUTH-7, CORE-AUTH-13). Self-hosted servers have no registration of
 * clients, so the server knows a fixed list. All are public clients: no secret, PKCE with S256 required. Each asks
 * only for the permissions in its [allowedScopes].
 */
enum class AppClient(
    val id: String,
    val kind: AppKind,
    /** Platform (lower case, as the app sends it) → the name shown on the connect page and in Devices. */
    val platforms: Map<String, String>,
    val allowedScopes: Set<AppScope>,
) {
    BROWSER_EXTENSION(
        id = "magnest-browser-extension",
        kind = AppKind.EXTENSION,
        platforms = mapOf("chrome" to "Magnest for Chrome", "edge" to "Magnest for Edge"),
        allowedScopes = setOf(AppScope.COLLECTIONS_READ, AppScope.IMAGES_WRITE),
    ) {
        /**
         * Any extension id is accepted (anyone may build an extension that asks; the connect page, which names the app
         * and needs the user's confirmation, is the protection): `https://<32 letters a-p>.chromiumapp.org/…`, the
         * address `chrome.identity.launchWebAuthFlow` gives Chrome and Edge extensions.
         */
        override fun allowsRedirectUri(redirectUri: String): Boolean {
            val uri = parse(redirectUri)
            return uri != null &&
                uri.scheme == "https" &&
                uri.rawUserInfo == null &&
                uri.port == -1 &&
                uri.rawFragment == null &&
                uri.host?.let(CHROMIUM_APP_HOST::matches) == true
        }
    },

    /**
     * The Android app (CORE-AUTH-13). Its return address is its own scheme, which any other Android app can claim too;
     * PKCE keeps a caught code useless, and the connect page, which names the app and needs the user's confirmation,
     * guards against an app that starts a connection itself (modules/auth/docs/app-tokens.md).
     */
    ANDROID_APP(
        id = "magnest-android",
        kind = AppKind.APP,
        platforms = mapOf("android" to "Magnest for Android"),
        allowedScopes =
            setOf(AppScope.COLLECTIONS_READ, AppScope.IMAGES_WRITE, AppScope.LIBRARY_READ, AppScope.LIBRARY_WRITE),
    ) {
        /** Exactly `io.projectmagnest.android:/connected`: no other path, no query, no fragment. */
        override fun allowsRedirectUri(redirectUri: String): Boolean = redirectUri == ANDROID_REDIRECT_URI
    },
    ;

    fun nameOn(platform: String): String? = platforms[platform]

    abstract fun allowsRedirectUri(redirectUri: String): Boolean

    companion object {
        const val MAX_REDIRECT_URI_LENGTH = 512
        const val ANDROID_REDIRECT_URI = "io.projectmagnest.android:/connected"
        private val CHROMIUM_APP_HOST = Regex("^[a-p]{32}\\.chromiumapp\\.org$")

        fun byId(id: String): AppClient? = entries.firstOrNull { it.id == id }

        private fun parse(redirectUri: String): URI? =
            redirectUri.takeIf { it.length <= MAX_REDIRECT_URI_LENGTH }?.let { runCatching { URI(it) }.getOrNull() }
    }
}

enum class AppKind { EXTENSION, APP }
