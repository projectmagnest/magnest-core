package io.projectmagnest.core.auth.application.usecase

import io.projectmagnest.core.auth.application.port.PendingSignInRepository
import io.projectmagnest.core.auth.application.port.WebSessionRepository
import io.projectmagnest.core.users.api.UserId
import org.springframework.transaction.annotation.Transactional

/**
 * Ends every session of a user and their open code steps, e.g. when an admin disables the account (CORE-USER-9).
 * Joins the caller's transaction. Requests of the user would fail anyway (the user is no longer active); this also
 * removes the sessions from the list of devices at once.
 */
open class SignOutEverywhereUseCase(
    private val sessions: WebSessionRepository,
    private val pendingSignIns: PendingSignInRepository,
) {
    @Transactional
    open fun execute(user: UserId) {
        sessions.deleteByUserExcept(user.value, keep = null)
        pendingSignIns.deleteByUser(user.value)
    }
}
