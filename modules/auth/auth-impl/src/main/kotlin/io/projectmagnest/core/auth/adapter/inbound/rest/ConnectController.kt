package io.projectmagnest.core.auth.adapter.inbound.rest

import io.projectmagnest.core.auth.application.usecase.ApproveConnectionCommand
import io.projectmagnest.core.auth.application.usecase.ConnectAppUseCase
import io.projectmagnest.core.auth.domain.AppKind
import io.projectmagnest.core.auth.domain.RawConnectRequest
import io.projectmagnest.core.openapi.auth.api.ConnectApi
import io.projectmagnest.core.openapi.auth.model.ConnectApproval
import io.projectmagnest.core.openapi.auth.model.ConnectRequest
import io.projectmagnest.core.openapi.auth.model.ConnectRequestInfo
import jakarta.servlet.http.HttpServletRequest
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.RestController
import io.projectmagnest.core.openapi.auth.model.AppKind as AppKindDto

/** The web app's connect page, where the user confirms that an app or extension may connect (CORE-AUTH-7). */
@RestController
class ConnectController(
    private val connect: ConnectAppUseCase,
    private val request: HttpServletRequest,
) : ConnectApi {
    override fun checkConnectRequest(connectRequest: ConnectRequest): ResponseEntity<ConnectRequestInfo> {
        val checked = connect.check(connectRequest.toRaw(), request.isSecure)
        return ResponseEntity.ok(
            ConnectRequestInfo(
                appName = checked.appName,
                appKind = if (checked.client.kind == AppKind.EXTENSION) AppKindDto.EXTENSION else AppKindDto.APP,
                platform = checked.platform,
                scopes = checked.orderedScopes.map { it.toDto() },
                redirectUri = checked.redirectUri,
                state = checked.state,
            ),
        )
    }

    override fun approveConnectRequest(connectRequest: ConnectRequest): ResponseEntity<ConnectApproval> {
        val redirectUrl =
            connect.approve(
                ApproveConnectionCommand(
                    request = connectRequest.toRaw(),
                    userId = currentPrincipal().user.id.value,
                    secureConnection = request.isSecure,
                ),
            )
        return ResponseEntity.ok(ConnectApproval(redirectUrl = redirectUrl))
    }

    private fun ConnectRequest.toRaw() =
        RawConnectRequest(
            clientId = clientId,
            redirectUri = redirectUri,
            codeChallenge = codeChallenge,
            codeChallengeMethod = codeChallengeMethod,
            scope = scope,
            state = state,
            platform = platform,
        )
}
