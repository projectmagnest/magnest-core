package io.projectmagnest.core.auth.adapter.inbound.event

import io.projectmagnest.core.auth.application.usecase.ForgetAccountUseCase
import io.projectmagnest.core.auth.application.usecase.SignOutEverywhereUseCase
import io.projectmagnest.core.users.api.UserDeleted
import io.projectmagnest.core.users.api.UserDisabled
import io.projectmagnest.core.users.api.UserPurged
import org.springframework.context.event.EventListener
import org.springframework.stereotype.Component

/**
 * Reacts to changes of accounts in the users context, synchronously in its transaction: if signing out fails, the
 * account is not disabled or deleted either.
 */
@Component
class UserEventsListener(
    private val signOutEverywhere: SignOutEverywhereUseCase,
    private val forgetAccount: ForgetAccountUseCase,
) {
    @EventListener
    fun onUserDisabled(event: UserDisabled) = signOutEverywhere.execute(event.userId)

    @EventListener
    fun onUserDeleted(event: UserDeleted) = signOutEverywhere.execute(event.userId)

    @EventListener
    fun onUserPurged(event: UserPurged) = forgetAccount.execute(event.userId)
}
