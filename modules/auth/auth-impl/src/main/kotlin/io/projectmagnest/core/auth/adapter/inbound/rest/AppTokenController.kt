package io.projectmagnest.core.auth.adapter.inbound.rest

import io.projectmagnest.core.auth.api.ServerIdentity
import io.projectmagnest.core.auth.application.usecase.CreateAppTokenCommand
import io.projectmagnest.core.auth.application.usecase.CreateAppTokenUseCase
import io.projectmagnest.core.auth.application.usecase.ManageAppTokenUseCase
import io.projectmagnest.core.openapi.ApiVersion
import io.projectmagnest.core.openapi.auth.api.AppTokenApi
import io.projectmagnest.core.openapi.auth.model.AppTokenGrant
import io.projectmagnest.core.openapi.auth.model.AppTokenInfo
import io.projectmagnest.core.openapi.auth.model.AppTokenRequest
import io.projectmagnest.core.openapi.auth.model.AppTokenUser
import io.projectmagnest.core.openapi.auth.model.ServerIdentityKey
import io.projectmagnest.core.users.api.UserSummary
import jakarta.servlet.http.HttpServletRequest
import org.springframework.http.CacheControl
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.RestController
import java.util.Base64

/** The token of an app or extension: getting it for a code, who it belongs to, signing out (CORE-AUTH-7). */
@RestController
class AppTokenController(
    private val createAppToken: CreateAppTokenUseCase,
    private val appTokens: ManageAppTokenUseCase,
    private val identity: ServerIdentity,
    private val request: HttpServletRequest,
) : AppTokenApi {
    override fun createAppToken(appTokenRequest: AppTokenRequest): ResponseEntity<AppTokenGrant> {
        val created =
            createAppToken.execute(
                CreateAppTokenCommand(
                    grantType = appTokenRequest.grantType,
                    code = appTokenRequest.code,
                    redirectUri = appTokenRequest.redirectUri,
                    clientId = appTokenRequest.clientId,
                    codeVerifier = appTokenRequest.codeVerifier,
                    secureConnection = request.isSecure,
                    clientAddress = request.remoteAddr,
                ),
            )
        return ResponseEntity
            .status(HttpStatus.CREATED)
            .cacheControl(CacheControl.noStore())
            .body(
                AppTokenGrant(
                    accessToken = created.secret.value,
                    tokenType = "Bearer",
                    scopes = created.scopes.map { it.toDto() },
                    deviceId = created.tokenId,
                    user = created.user.toDto(),
                    serverIdentity =
                        ServerIdentityKey(
                            algorithm = ServerIdentityKey.Algorithm.ED25519,
                            publicKey = Base64.getUrlEncoder().withoutPadding().encodeToString(identity.publicKey()),
                        ),
                    apiVersion = ApiVersion.CURRENT,
                ),
            )
    }

    override fun getCurrentAppToken(): ResponseEntity<AppTokenInfo> {
        val principal = currentPrincipal()
        val token = appTokens.find(principal.user.id.value, checkNotNull(principal.appTokenId))
        return ResponseEntity.ok(
            AppTokenInfo(
                deviceId = token.id,
                appName = token.appName,
                scopes = token.scopes.sortedBy { it.ordinal }.map { it.toDto() },
                user = principal.user.toDto(),
            ),
        )
    }

    override fun revokeCurrentAppToken(): ResponseEntity<Unit> {
        appTokens.revoke(checkNotNull(currentPrincipal().appTokenId))
        return ResponseEntity.noContent().build()
    }

    private fun UserSummary.toDto() = AppTokenUser(userId = id.value, username = username, displayName = displayName)
}
