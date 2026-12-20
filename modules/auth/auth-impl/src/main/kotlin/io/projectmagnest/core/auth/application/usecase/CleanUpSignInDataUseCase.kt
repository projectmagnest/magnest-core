package io.projectmagnest.core.auth.application.usecase

import io.projectmagnest.core.auth.application.port.FailedSignInStore
import io.projectmagnest.core.auth.application.port.PendingSignInRepository
import io.projectmagnest.core.auth.application.port.WebSessionRepository
import io.projectmagnest.core.auth.domain.WebSession
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.Duration

/**
 * Removes what is no longer needed: sessions unused for 30 days (they no longer work anyway, CORE-AUTH-3) and
 * counts of wrong attempts with no wrong attempt for a day (CORE-AUTH-2, "old rows are removed"), and password
 * steps whose 5 minutes for the second factor code are over (CORE-AUTH-5).
 */
open class CleanUpSignInDataUseCase(
    private val sessions: WebSessionRepository,
    private val failedSignIns: FailedSignInStore,
    private val pendingSignIns: PendingSignInRepository,
    private val clock: Clock,
) {
    @Transactional
    open fun execute(): CleanUpResult {
        val now = clock.instant()
        return CleanUpResult(
            sessionsRemoved = sessions.deleteUnusedSince(now.minus(WebSession.IDLE_TIMEOUT)),
            failedSignInsRemoved = failedSignIns.deleteIdleSince(now.minus(FAILED_SIGN_IN_RETENTION)),
            pendingSignInsRemoved = pendingSignIns.deleteExpiredSince(now),
        )
    }

    companion object {
        /** Longer than the longest wait (15 minutes), so a count never disappears while it still slows anyone down. */
        val FAILED_SIGN_IN_RETENTION: Duration = Duration.ofDays(1)
    }
}

data class CleanUpResult(
    val sessionsRemoved: Int,
    val failedSignInsRemoved: Int,
    val pendingSignInsRemoved: Int,
)
