package io.projectmagnest.core.setup.application.usecase

import io.projectmagnest.core.setup.application.port.InstallationRepository
import io.projectmagnest.core.setup.application.port.SetupCodeProvider
import io.projectmagnest.core.setup.domain.InstallationSettings

/** Decides what the log says about setup when the server starts (CORE-START-3, CORE-START-4). */
class AnnounceSetupUseCase(
    private val repository: InstallationRepository,
    private val settings: InstallationSettings,
    private val setupCode: SetupCodeProvider,
) {
    fun execute(): SetupAnnouncementResult =
        when {
            repository.find()?.isSetupOpen == false -> SetupAnnouncementResult.Completed
            settings.requiresSetupCode -> SetupAnnouncementResult.OpenWithCode(setupCode.current().display)
            else -> SetupAnnouncementResult.Open
        }
}

sealed interface SetupAnnouncementResult {
    data object Completed : SetupAnnouncementResult

    data object Open : SetupAnnouncementResult

    data class OpenWithCode(
        val code: String,
    ) : SetupAnnouncementResult {
        override fun toString(): String = "OpenWithCode(***)"
    }
}
