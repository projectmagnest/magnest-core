package io.projectmagnest.core.auth.application.usecase

import io.projectmagnest.core.auth.application.port.PasswordChecker
import io.projectmagnest.core.auth.application.port.PendingSignInRepository
import io.projectmagnest.core.auth.application.port.WebSessionRepository
import io.projectmagnest.core.auth.domain.WrongPasswordException
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

/**
 * Changes the signed-in user's password (CORE-AUTH-9): the current one is required, the new one only must not be
 * empty. Every other browser (later also apps and extensions) is signed out in the same transaction; this one stays.
 */
open class ChangePasswordUseCase(
    private val confirmPassword: ConfirmPasswordUseCase,
    private val passwords: PasswordChecker,
    private val sessions: WebSessionRepository,
    private val pendingSignIns: PendingSignInRepository,
) {
    @Transactional(noRollbackFor = [WrongPasswordException::class])
    open fun execute(command: ChangePasswordCommand) {
        confirmPassword.execute(command.userId, command.currentPassword, command.clientAddress)
        passwords.changePassword(command.userId, command.newPassword)
        sessions.deleteByUserExcept(command.userId, keep = command.currentSessionId)
        pendingSignIns.deleteByUser(command.userId)
    }
}

data class ChangePasswordCommand(
    val userId: UUID,
    val currentPassword: String,
    val newPassword: String,
    /** The session of the browser that asks; it stays signed in. */
    val currentSessionId: UUID?,
    val clientAddress: String,
) {
    override fun toString(): String = "ChangePasswordCommand(userId=$userId, currentSessionId=$currentSessionId)"
}
