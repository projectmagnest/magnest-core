package io.projectmagnest.core.auth.application.usecase

import io.projectmagnest.core.auth.application.port.SecondFactorRepository
import io.projectmagnest.core.users.api.UserId
import org.springframework.transaction.annotation.Transactional
import java.time.Instant

/** Since when users have a working second factor, for Admin › Users (CORE-USER-8). Nothing about the secret. */
open class ListSecondFactorsUseCase(
    private val secondFactors: SecondFactorRepository,
) {
    @Transactional(readOnly = true)
    open fun since(users: Collection<UserId>): Map<UserId, Instant> =
        secondFactors
            .enabledSince(users.map { it.value })
            .mapKeys { UserId(it.key) }
}
