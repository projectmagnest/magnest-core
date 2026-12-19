package io.projectmagnest.core.setup.adapter.inbound.rest

import io.projectmagnest.core.openapi.ApiVersion
import io.projectmagnest.core.openapi.setup.api.ServerApi
import io.projectmagnest.core.openapi.setup.model.ServerInfo
import io.projectmagnest.core.setup.api.InstallationType
import io.projectmagnest.core.setup.application.usecase.GetServerInfoUseCase
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.RestController
import io.projectmagnest.core.openapi.setup.model.InstallationType as InstallationTypeDto

@RestController
class ServerInfoController(
    private val getServerInfo: GetServerInfoUseCase,
) : ServerApi {
    override fun getServerInfo(): ResponseEntity<ServerInfo> {
        val info = getServerInfo.execute()
        return ResponseEntity.ok(
            ServerInfo(
                apiVersion = ApiVersion.CURRENT,
                serverVersion = info.serverVersion,
                installationType = info.installationType.toDto(),
            ),
        )
    }

    private fun InstallationType.toDto(): InstallationTypeDto =
        when (this) {
            InstallationType.HOME -> InstallationTypeDto.HOME
            InstallationType.PUBLIC -> InstallationTypeDto.PUBLIC
        }
}
