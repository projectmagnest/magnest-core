package io.projectmagnest.core.setup.application.usecase

import io.projectmagnest.core.setup.application.port.InstallationRepository
import io.projectmagnest.core.setup.domain.InstallationSettings

/** What the web app needs to know before anyone is signed in (CORE-START-3, 4, 6). */
class GetSetupStatusUseCase(
    private val repository: InstallationRepository,
    private val settings: InstallationSettings,
) {
    fun execute(query: GetSetupStatusQuery): SetupStatusResult {
        val open = repository.find()?.isSetupOpen ?: true
        return SetupStatusResult(
            open = open,
            setupCodeRequired = open && settings.requiresSetupCode,
            httpsRequired = settings.refusesConnection(query.secureConnection),
            secureConnection = query.secureConnection,
        )
    }
}

data class GetSetupStatusQuery(
    val secureConnection: Boolean,
)

data class SetupStatusResult(
    val open: Boolean,
    val setupCodeRequired: Boolean,
    val httpsRequired: Boolean,
    val secureConnection: Boolean,
)
