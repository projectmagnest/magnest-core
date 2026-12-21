package io.projectmagnest.core.auth.application.usecase

import io.projectmagnest.core.auth.application.port.AccessTokenRepository
import io.projectmagnest.core.auth.application.port.UserActivity
import io.projectmagnest.core.auth.application.port.UserDirectory
import io.projectmagnest.core.auth.domain.AccessToken
import io.projectmagnest.core.auth.domain.AppTokenSecret
import io.projectmagnest.core.users.api.UserId
import io.projectmagnest.core.users.api.UserSummary
import org.springframework.transaction.annotation.Transactional
import java.time.Clock

/**
 * Finds the user of a request with `Authorization: Bearer` (CORE-AUTH-7). A token unused for 90 days ends here, and
 * so does one whose user was disabled or deleted. Use is recorded at most once a minute, also as the user's last use
 * (CORE-USER-4).
 */
open class AuthenticateAppTokenUseCase(
    private val tokens: AccessTokenRepository,
    private val users: UserDirectory,
    private val activity: UserActivity,
    private val clock: Clock,
) {
    /** The token and its user, or `null` if the token does not work (the request answers 401). */
    @Transactional
    open fun execute(rawToken: String): AuthenticatedAppTokenResult? {
        val token = AppTokenSecret.parse(rawToken)?.let { tokens.findByTokenHash(it.hash()) } ?: return null
        val now = clock.instant()
        val user = token.takeUnless { it.isExpired(now) }?.let { users.findActiveUser(UserId(it.userId)) }
        if (user == null) {
            tokens.delete(token.id)
        } else if (token.shouldRecordUse(now)) {
            tokens.recordUse(token.id, now)
            activity.recordUse(user.id, now)
        }
        return user?.let { AuthenticatedAppTokenResult(token, it) }
    }
}

data class AuthenticatedAppTokenResult(
    val token: AccessToken,
    val user: UserSummary,
)
