package io.projectmagnest.core.auth.adapter.inbound.facade

import io.projectmagnest.core.auth.application.usecase.ListSecondFactorsUseCase
import io.projectmagnest.core.auth.application.usecase.TurnOffSecondFactorForUserUseCase
import io.projectmagnest.core.users.api.AccountAccess
import io.projectmagnest.core.users.api.UserId
import org.springframework.stereotype.Component
import java.time.Instant

/** Implements the users context's [AccountAccess] for Admin › Users (CORE-USER-8). */
@Component
class AccountAccessAdapter(
    private val secondFactors: ListSecondFactorsUseCase,
    private val turnOff: TurnOffSecondFactorForUserUseCase,
) : AccountAccess {
    override fun secondFactorSince(users: Collection<UserId>): Map<UserId, Instant> = secondFactors.since(users)

    override fun turnOffSecondFactor(id: UserId): Boolean = turnOff.execute(id)
}
