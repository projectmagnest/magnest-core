package io.projectmagnest.core.auth.application.usecase

import io.projectmagnest.core.auth.application.port.PasswordChecker
import io.projectmagnest.core.auth.domain.LoginKey
import io.projectmagnest.core.auth.domain.WrongPasswordException
import java.util.UUID

/**
 * Asks a signed-in user for the password again before a sensitive change (second factor, recovery codes, password).
 * Wrong answers count like wrong sign-ins of the account (CORE-AUTH-2), so an open browser cannot be used to guess it.
 */
class ConfirmPasswordUseCase(
    private val passwords: PasswordChecker,
    private val attempts: CountFailedAttemptsUseCase,
) {
    /** Throws [WrongPasswordException] unless [password] is right. Needs the caller's transaction. */
    fun execute(
        userId: UUID,
        password: String,
        clientAddress: String,
    ) {
        if (!isRight(userId, password, clientAddress)) throw WrongPasswordException()
    }

    /**
     * Whether [password] is right; a wrong one is counted in the caller's transaction. For other contexts, which
     * answer with their own error (users-api `PasswordConfirmation`).
     */
    fun isRight(
        userId: UUID,
        password: String,
        clientAddress: String,
    ): Boolean =
        attempts.attempt(
            LoginKey.forAccount(userId),
            clientAddress,
        ) { passwords.verifyPassword(userId, password) }
}
