package io.projectmagnest.core.setup.application.usecase

import io.projectmagnest.core.setup.api.InstallationType
import io.projectmagnest.core.setup.application.port.InstallationRepository
import io.projectmagnest.core.setup.application.port.ServerVersionProvider
import io.projectmagnest.core.setup.domain.InstallationSettings
import io.projectmagnest.core.setup.domain.ServerIdentityKeyPair

/**
 * Public information about this server, for apps and extensions that connect to it: what it is, whether its setup is
 * finished, whether this connection would be refused for plain HTTP (CORE-AUTH-7), and its identity (EXT-CONN-4).
 */
class GetServerInfoUseCase(
    private val settings: InstallationSettings,
    private val versionProvider: ServerVersionProvider,
    private val repository: InstallationRepository,
    private val identity: ServerIdentityKeyPair,
) {
    fun execute(secureConnection: Boolean): ServerInfoResult =
        ServerInfoResult(
            serverVersion = versionProvider.serverVersion(),
            installationType = settings.installationType,
            setupOpen = repository.find()?.isSetupOpen ?: true,
            httpsRequired = settings.refusesConnection(secureConnection),
            identityPublicKey = identity.publicKey(),
        )
}

class ServerInfoResult(
    val serverVersion: String,
    val installationType: InstallationType,
    val setupOpen: Boolean,
    val httpsRequired: Boolean,
    val identityPublicKey: ByteArray,
)
