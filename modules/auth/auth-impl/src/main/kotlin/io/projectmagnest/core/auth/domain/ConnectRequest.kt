package io.projectmagnest.core.auth.domain

import io.projectmagnest.core.auth.api.AppScope

/**
 * The parameters an app sends to the connect page (CORE-AUTH-7), checked. Built only by [parse], which refuses
 * anything not allowed, so the page never sends the browser to a redirect URI that was not checked.
 */
data class ConnectRequest(
    val client: AppClient,
    val platform: String,
    val appName: String,
    val redirectUri: String,
    val codeChallenge: String,
    val scopes: Set<AppScope>,
    val state: String,
) {
    /** The scopes in a fixed order, as stored and shown. */
    val orderedScopes: List<AppScope> get() = AppScope.entries.filter { it in scopes }

    companion object {
        const val MAX_STATE_LENGTH = 512
        private const val MAX_SCOPE_LENGTH = 200

        /**
         * Checks in the order the connect page reports problems: shape, client, redirect URI, PKCE, scopes,
         * platform.
         */
        fun parse(raw: RawConnectRequest): ConnectRequest {
            ensure(raw.state.length <= MAX_STATE_LENGTH && raw.scope.length <= MAX_SCOPE_LENGTH) {
                ConnectRequestInvalidException()
            }
            val client = AppClient.byId(raw.clientId).orFail { ClientUnknownException() }
            ensure(client.allowsRedirectUri(raw.redirectUri)) { RedirectUriInvalidException() }
            ensure(raw.codeChallengeMethod == Pkce.METHOD && Pkce.isChallenge(raw.codeChallenge)) {
                PkceRequiredException()
            }
            val names = raw.scope.split(' ').filter { it.isNotEmpty() }
            val scopes = names.mapNotNull { AppScope.fromValue(it) }.toSet()
            ensure(names.isNotEmpty() && scopes.size == names.toSet().size) { ScopeInvalidException() }
            // A client asks only for its own permissions: the extension never gets the Android app's (CORE-AUTH-13).
            ensure(client.allowedScopes.containsAll(scopes)) { ScopeInvalidException() }
            val platform = raw.platform.lowercase()
            val appName = client.nameOn(platform).orFail { PlatformUnknownException() }
            return ConnectRequest(client, platform, appName, raw.redirectUri, raw.codeChallenge, scopes, raw.state)
        }

        private inline fun ensure(
            condition: Boolean,
            error: () -> RuntimeException,
        ) {
            if (!condition) throw error()
        }

        private inline fun <T : Any> T?.orFail(error: () -> RuntimeException): T = this ?: throw error()
    }
}

/** The parameters as sent. */
data class RawConnectRequest(
    val clientId: String,
    val redirectUri: String,
    val codeChallenge: String,
    val codeChallengeMethod: String,
    val scope: String,
    val state: String,
    val platform: String,
)

/** Scopes as stored in the database: their names separated by spaces. */
object Scopes {
    fun format(scopes: Collection<AppScope>): String =
        AppScope.entries.filter { it in scopes }.joinToString(" ") { it.value }

    fun parse(stored: String): Set<AppScope> = stored.split(' ').mapNotNull { AppScope.fromValue(it) }.toSet()
}
