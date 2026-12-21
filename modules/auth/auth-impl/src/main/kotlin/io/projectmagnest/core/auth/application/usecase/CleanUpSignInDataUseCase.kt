package io.projectmagnest.core.auth.application.usecase

import io.projectmagnest.core.auth.application.port.AccessTokenRepository
import io.projectmagnest.core.auth.application.port.AuthorizationCodeRepository
import io.projectmagnest.core.auth.application.port.FailedSignInStore
import io.projectmagnest.core.auth.application.port.PendingSignInRepository
import io.projectmagnest.core.auth.application.port.WebSessionRepository
import io.projectmagnest.core.auth.domain.AccessToken
import io.projectmagnest.core.auth.domain.WebSession
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.Duration

/**
 * Removes what is no longer needed: sessions unused for 30 days (they no longer work anyway, CORE-AUTH-3) and counts
 * of wrong attempts with no wrong attempt for a day (CORE-AUTH-2, "old rows are removed"), and password steps whose
 * 5 minutes for the second factor code are over (CORE-AUTH-5), app tokens unused for 90 days and connect codes
 * expired for a day (CORE-AUTH-7).
 */
open class CleanUpSignInDataUseCase(
    private val sessions: WebSessionRepository,
    private val failedSignIns: FailedSignInStore,
    private val pendingSignIns: PendingSignInRepository,
    private val tokens: AccessTokenRepository,
    private val codes: AuthorizationCodeRepository,
    private val clock: Clock,
) {
    @Transactional
    open fun execute(): CleanUpResult {
        val now = clock.instant()
        return CleanUpResult(
            sessionsRemoved = sessions.deleteUnusedSince(now.minus(WebSession.IDLE_TIMEOUT)),
            failedSignInsRemoved = failedSignIns.deleteIdleSince(now.minus(FAILED_SIGN_IN_RETENTION)),
            pendingSignInsRemoved = pendingSignIns.deleteExpiredSince(now),
            appTokensRemoved = tokens.deleteUnusedSince(now.minus(AccessToken.IDLE_TIMEOUT)),
            connectCodesRemoved = codes.deleteExpiredSince(now.minus(CONNECT_CODE_RETENTION)),
        )
    }

    companion object {
        /** Longer than the longest wait (15 minutes), so a count never disappears while it still slows anyone down. */
        val FAILED_SIGN_IN_RETENTION: Duration = Duration.ofDays(1)

        /**
         * Used and expired connect codes are kept a day, so a code sent again a little later still ends the token it
         * gave (CORE-AUTH-7).
         */
        val CONNECT_CODE_RETENTION: Duration = Duration.ofDays(1)
    }
}

data class CleanUpResult(
    val sessionsRemoved: Int,
    val failedSignInsRemoved: Int,
    val pendingSignInsRemoved: Int,
    val appTokensRemoved: Int = 0,
    val connectCodesRemoved: Int = 0,
)
