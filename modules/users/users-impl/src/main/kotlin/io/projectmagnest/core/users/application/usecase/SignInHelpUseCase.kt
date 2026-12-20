package io.projectmagnest.core.users.application.usecase

import io.projectmagnest.core.users.api.AccountAccess
import io.projectmagnest.core.users.api.ResetLink
import io.projectmagnest.core.users.api.UserId
import io.projectmagnest.core.users.application.port.UserAdministrationRepository
import io.projectmagnest.core.users.domain.SecondFactorOffException
import io.projectmagnest.core.users.domain.UserDisabledException
import io.projectmagnest.core.users.domain.UserStatus
import org.springframework.transaction.annotation.Transactional

/**
 * An admin helps a user who cannot sign in: a reset link for a forgotten password (CORE-USER-7), or turning off a
 * second factor whose phone and recovery codes are lost (CORE-USER-8). The admin never sees the password.
 */
open class SignInHelpUseCase(
    private val users: UserAdministrationRepository,
    private val resetLinks: ResetLinksUseCase,
    private val access: AccountAccess,
) {
    /** A new reset link for the active user [id]; older open ones stop working (CORE-AUTH-10). */
    @Transactional
    open fun createResetLink(
        admin: UserId,
        id: UserId,
    ): ResetLink {
        val user = users.startChange(admin, id)
        if (user.status != UserStatus.ACTIVE) throw UserDisabledException()
        return resetLinks.create(id, admin)
    }

    /** The user sees a notice after the next sign-in. Throws `users.second-factor-off` if it was off. */
    @Transactional
    open fun turnOffSecondFactor(
        admin: UserId,
        id: UserId,
    ) {
        users.startChange(admin, id)
        if (!access.turnOffSecondFactor(id)) throw SecondFactorOffException()
    }
}
