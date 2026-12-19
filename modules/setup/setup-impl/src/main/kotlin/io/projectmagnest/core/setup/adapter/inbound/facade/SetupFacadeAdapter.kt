package io.projectmagnest.core.setup.adapter.inbound.facade

import io.projectmagnest.core.setup.api.InstallationType
import io.projectmagnest.core.setup.api.SetupFacade
import io.projectmagnest.core.setup.domain.InstallationSettings
import org.springframework.stereotype.Component

/** Implements the setup context's public facade for other contexts. */
@Component
class SetupFacadeAdapter(
    private val settings: InstallationSettings,
) : SetupFacade {
    override fun installationType(): InstallationType = settings.installationType

    override fun requiresHttps(): Boolean = settings.requiresHttps
}
