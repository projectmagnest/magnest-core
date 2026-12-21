package io.projectmagnest.core.auth.adapter.inbound.facade

import io.projectmagnest.core.auth.api.AccessFacade
import io.projectmagnest.core.auth.application.usecase.SignOutEverywhereUseCase
import io.projectmagnest.core.users.api.UserId
import org.springframework.stereotype.Component

@Component
class AccessFacadeAdapter(
    private val signOutEverywhere: SignOutEverywhereUseCase,
) : AccessFacade {
    override fun signOutEverywhere(userId: UserId) = signOutEverywhere.execute(userId)

    override fun revokeAllAppTokens(): Int = signOutEverywhere.revokeAllAppTokens()
}
