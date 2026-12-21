package io.projectmagnest.core.auth.application.usecase

import io.projectmagnest.core.auth.api.HttpsRequirement
import io.projectmagnest.core.auth.application.port.AuthorizationCodeRepository
import io.projectmagnest.core.auth.domain.AuthorizationCode
import io.projectmagnest.core.auth.domain.AuthorizationCodeSecret
import io.projectmagnest.core.auth.domain.ConnectRequest
import io.projectmagnest.core.auth.domain.HttpsRequiredException
import io.projectmagnest.core.auth.domain.RawConnectRequest
import org.springframework.transaction.annotation.Transactional
import java.net.URLEncoder
import java.time.Clock
import java.util.UUID

/**
 * The connect page (CORE-AUTH-7): an app or extension asks for access, the signed-in user confirms. [check] tells the
 * page which app asks and for what; [approve] creates the one-time code the app exchanges for its token
 * ([CreateAppTokenUseCase]). Nothing is granted without [approve]. On a public server both need HTTPS, like signing in.
 */
open class ConnectAppUseCase(
    private val httpsRequirement: HttpsRequirement,
    private val codes: AuthorizationCodeRepository,
    private val clock: Clock,
) {
    open fun check(
        raw: RawConnectRequest,
        secureConnection: Boolean,
    ): ConnectRequest {
        requireHttps(secureConnection)
        return ConnectRequest.parse(raw)
    }

    @Transactional
    open fun approve(command: ApproveConnectionCommand): String {
        val request = check(command.request, command.secureConnection)
        val secret = AuthorizationCodeSecret.generate()
        codes.insert(
            AuthorizationCode(
                codeHash = secret.hash(),
                userId = command.userId,
                client = request.client,
                platform = request.platform,
                redirectUri = request.redirectUri,
                codeChallenge = request.codeChallenge,
                scopes = request.scopes,
                expiresAt = clock.instant().plus(AuthorizationCode.LIFETIME),
                usedAt = null,
                accessTokenId = null,
            ),
        )
        return redirectWith(request.redirectUri, "code" to secret.value, "state" to request.state)
    }

    private fun requireHttps(secureConnection: Boolean) {
        if (httpsRequirement.requiresHttps() && !secureConnection) throw HttpsRequiredException()
    }

    companion object {
        /** [uri] with the parameters added to its query (RFC 6749 section 4.1.2). */
        fun redirectWith(
            uri: String,
            vararg parameters: Pair<String, String>,
        ): String {
            val query = parameters.joinToString("&") { (name, value) -> "$name=${encode(value)}" }
            val separator = if ('?' in uri) "&" else "?"
            return uri + separator + query
        }

        private fun encode(value: String): String = URLEncoder.encode(value, Charsets.UTF_8).replace("+", "%20")
    }
}

data class ApproveConnectionCommand(
    val request: RawConnectRequest,
    val userId: UUID,
    val secureConnection: Boolean,
)
