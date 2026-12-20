package io.projectmagnest.core.auth.adapter.inbound.facade

import io.projectmagnest.core.auth.application.usecase.ConfirmPasswordUseCase
import io.projectmagnest.core.users.api.PasswordConfirmation
import io.projectmagnest.core.users.api.UserId
import org.springframework.stereotype.Component

/** Implements the users context's [PasswordConfirmation] (CORE-USER-11: changing the email address). */
@Component
class PasswordConfirmationAdapter(
    private val confirmPassword: ConfirmPasswordUseCase,
) : PasswordConfirmation {
    override fun confirm(
        user: UserId,
        password: String,
        clientAddress: String,
    ): Boolean = confirmPassword.isRight(user.value, password, clientAddress)
}
