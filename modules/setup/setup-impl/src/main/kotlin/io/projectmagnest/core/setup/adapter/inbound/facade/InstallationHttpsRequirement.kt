package io.projectmagnest.core.setup.adapter.inbound.facade

import io.projectmagnest.core.auth.api.HttpsRequirement
import io.projectmagnest.core.setup.domain.InstallationSettings
import org.springframework.stereotype.Component

/** Tells the auth context whether signing in needs HTTPS: the same rule as the setup page (CORE-START-6). */
@Component
class InstallationHttpsRequirement(
    private val settings: InstallationSettings,
) : HttpsRequirement {
    override fun requiresHttps(): Boolean = settings.requiresHttps
}
