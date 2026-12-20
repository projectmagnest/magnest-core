package io.projectmagnest.core.auth.application.usecase

import io.projectmagnest.core.auth.application.port.UserActivity
import io.projectmagnest.core.auth.application.port.UserDirectory
import io.projectmagnest.core.auth.application.port.WebSessionRepository
import io.projectmagnest.core.auth.domain.SessionToken
import io.projectmagnest.core.users.api.UserId
import io.projectmagnest.core.users.api.UserSummary
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.util.UUID

/**
 * Finds the signed-in user of a request from its session cookie. A session unused for 30 days ends here; so does
 * one whose user was disabled or deleted. Use is recorded at most once a minute (CORE-AUTH-3), also as the user's
 * last use (CORE-USER-4).
 */
open class AuthenticateWebSessionUseCase(
    private val repository: WebSessionRepository,
    private val users: UserDirectory,
    private val activity: UserActivity,
    private val clock: Clock,
) {
    @Transactional
    open fun execute(rawToken: String?): AuthenticateWebSessionResult {
        val token = SessionToken.parse(rawToken) ?: return AuthenticateWebSessionResult.SignedOut
        return authenticate(token)
    }

    private fun authenticate(token: SessionToken): AuthenticateWebSessionResult {
        val session = repository.findByTokenHash(token.hash())
        val now = clock.instant()
        val active =
            session
                ?.takeUnless { it.isExpired(now) }
                ?.let { live -> users.findActiveUser(UserId(live.userId))?.let { user -> live to user } }
        if (active == null) {
            // Expired, or the user was disabled or deleted: the session ends for good.
            session?.let { repository.delete(it.id) }
            return AuthenticateWebSessionResult.Ended
        }
        val (live, user) = active
        val recordUse = live.shouldRecordUse(now)
        if (recordUse) {
            repository.recordUse(live.id, now)
            activity.recordUse(user.id, now)
        }
        return AuthenticateWebSessionResult.SignedIn(user, live.id, renewed = recordUse)
    }
}

sealed interface AuthenticateWebSessionResult {
    /** No session cookie, or one that cannot be a token. */
    data object SignedOut : AuthenticateWebSessionResult

    /** The cookie names a session that no longer exists or just ended; the cookie should be removed. */
    data object Ended : AuthenticateWebSessionResult

    /** @property renewed use was recorded now; send the cookie again so the browser keeps it 30 more days. */
    data class SignedIn(
        val user: UserSummary,
        val sessionId: UUID,
        val renewed: Boolean,
    ) : AuthenticateWebSessionResult
}
