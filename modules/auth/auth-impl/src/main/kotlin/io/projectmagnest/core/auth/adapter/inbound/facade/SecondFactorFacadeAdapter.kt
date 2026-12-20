package io.projectmagnest.core.auth.adapter.inbound.facade

import io.projectmagnest.core.auth.api.SecondFactorFacade
import io.projectmagnest.core.auth.application.usecase.TurnOffSecondFactorForUserUseCase
import io.projectmagnest.core.users.api.UserId
import org.springframework.stereotype.Component

/** Implements [SecondFactorFacade] for the server command (CORE-AUTH-12). */
@Component
class SecondFactorFacadeAdapter(
    private val turnOff: TurnOffSecondFactorForUserUseCase,
) : SecondFactorFacade {
    override fun turnOffForUser(id: UserId): Boolean = turnOff.execute(id)
}
