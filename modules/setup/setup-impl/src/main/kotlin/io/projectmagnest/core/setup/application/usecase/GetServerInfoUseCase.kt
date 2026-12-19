package io.projectmagnest.core.setup.application.usecase

import io.projectmagnest.core.setup.api.InstallationType
import io.projectmagnest.core.setup.application.port.ServerVersionProvider
import io.projectmagnest.core.setup.domain.InstallationSettings

/** Public information about this server, for apps and extensions that connect to it. */
class GetServerInfoUseCase(
    private val settings: InstallationSettings,
    private val versionProvider: ServerVersionProvider,
) {
    fun execute(): ServerInfoResult =
        ServerInfoResult(
            serverVersion = versionProvider.serverVersion(),
            installationType = settings.installationType,
        )
}

data class ServerInfoResult(
    val serverVersion: String,
    val installationType: InstallationType,
)
