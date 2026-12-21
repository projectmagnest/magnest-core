package io.projectmagnest.core.setup.adapter.inbound.rest

import io.projectmagnest.core.openapi.ApiVersion
import io.projectmagnest.core.openapi.setup.api.ServerApi
import io.projectmagnest.core.openapi.setup.model.IdentityProof
import io.projectmagnest.core.openapi.setup.model.IdentityProofRequest
import io.projectmagnest.core.openapi.setup.model.ServerIdentityKey
import io.projectmagnest.core.openapi.setup.model.ServerInfo
import io.projectmagnest.core.setup.api.InstallationType
import io.projectmagnest.core.setup.application.usecase.GetServerInfoUseCase
import io.projectmagnest.core.setup.application.usecase.ProveServerIdentityUseCase
import jakarta.servlet.http.HttpServletRequest
import org.springframework.http.CacheControl
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.RestController
import java.util.Base64
import io.projectmagnest.core.openapi.setup.model.InstallationType as InstallationTypeDto

/** What apps and extensions ask before anyone signs in: server info and the identity proof (EXT-CONN-1, 4). */
@RestController
class ServerInfoController(
    private val getServerInfo: GetServerInfoUseCase,
    private val proveIdentity: ProveServerIdentityUseCase,
    private val request: HttpServletRequest,
) : ServerApi {
    override fun getServerInfo(): ResponseEntity<ServerInfo> {
        val info = getServerInfo.execute(request.isSecure)
        return ResponseEntity.ok(
            ServerInfo(
                apiVersion = ApiVersion.CURRENT,
                serverVersion = info.serverVersion,
                installationType = info.installationType.toDto(),
                setupOpen = info.setupOpen,
                httpsRequired = info.httpsRequired,
                identity =
                    ServerIdentityKey(
                        algorithm = ServerIdentityKey.Algorithm.ED25519,
                        publicKey = base64Url(info.identityPublicKey),
                    ),
            ),
        )
    }

    override fun proveServerIdentity(identityProofRequest: IdentityProofRequest): ResponseEntity<IdentityProof> {
        val proof = proveIdentity.execute(identityProofRequest.nonce, request.remoteAddr)
        return ResponseEntity
            .ok()
            .cacheControl(CacheControl.noStore())
            .body(IdentityProof(publicKey = base64Url(proof.publicKey), signature = base64Url(proof.signature)))
    }

    private fun base64Url(bytes: ByteArray): String = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)

    private fun InstallationType.toDto(): InstallationTypeDto =
        when (this) {
            InstallationType.HOME -> InstallationTypeDto.HOME
            InstallationType.PUBLIC -> InstallationTypeDto.PUBLIC
        }
}
