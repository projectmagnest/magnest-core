package io.projectmagnest.core.setup.adapter.outbound.auth

import io.projectmagnest.core.auth.api.AccessFacade
import io.projectmagnest.core.setup.application.port.AppAccess
import org.springframework.stereotype.Component

@Component
class AccessFacadeAppAccess(
    private val access: AccessFacade,
) : AppAccess {
    override fun revokeAllAppTokens(): Int = access.revokeAllAppTokens()
}
