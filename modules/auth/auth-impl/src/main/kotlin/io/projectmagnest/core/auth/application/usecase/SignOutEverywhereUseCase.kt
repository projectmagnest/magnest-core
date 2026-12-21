package io.projectmagnest.core.auth.application.usecase

import io.projectmagnest.core.auth.application.port.AccessTokenRepository
import io.projectmagnest.core.auth.application.port.AuthorizationCodeRepository
import io.projectmagnest.core.auth.application.port.PendingSignInRepository
import io.projectmagnest.core.auth.application.port.WebSessionRepository
import io.projectmagnest.core.users.api.UserId
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

/**
 * Signs a user out of every browser, app and extension: their sessions, open code steps, access tokens and unused
 * connect codes, e.g. when an admin disables the account (CORE-USER-9) or turns off the second factor
 * (CORE-USER-8). Joins the caller's transaction. Requests of a disabled user would fail anyway; this also removes the
 * devices from the list at once.
 */
open class SignOutEverywhereUseCase(
    private val sessions: WebSessionRepository,
    private val pendingSignIns: PendingSignInRepository,
    private val tokens: AccessTokenRepository,
    private val codes: AuthorizationCodeRepository,
) {
    @Transactional
    open fun execute(user: UserId) {
        signOutOthers(user.value, keepSessionId = null)
    }

    /**
     * Ends every session except [keepSessionId], every open code step, every app token and connect code of [userId]:
     * "All other browsers, apps and extensions are signed out" (CORE-AUTH-8, 9).
     */
    @Transactional
    open fun signOutOthers(
        userId: UUID,
        keepSessionId: UUID?,
    ) {
        sessions.deleteByUserExcept(userId, keep = keepSessionId)
        pendingSignIns.deleteByUser(userId)
        tokens.deleteByUserExcept(userId, keep = null)
        codes.deleteByUser(userId)
    }

    @Transactional
    open fun revokeAllAppTokens(): Int = tokens.deleteAll()
}
