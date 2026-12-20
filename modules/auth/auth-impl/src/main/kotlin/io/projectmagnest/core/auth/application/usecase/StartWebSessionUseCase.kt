package io.projectmagnest.core.auth.application.usecase

import io.projectmagnest.core.auth.application.port.UserActivity
import io.projectmagnest.core.auth.application.port.WebSessionRepository
import io.projectmagnest.core.auth.domain.SessionToken
import io.projectmagnest.core.auth.domain.WebSession
import io.projectmagnest.core.users.api.UserId
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.util.UUID

/** Signs a browser in: creates a session and returns its token for the cookie. */
open class StartWebSessionUseCase(
    private val repository: WebSessionRepository,
    private val activity: UserActivity,
    private val clock: Clock,
    private val newId: () -> UUID = UUID::randomUUID,
    private val newToken: () -> SessionToken = SessionToken::generate,
) {
    @Transactional
    open fun execute(command: StartWebSessionCommand): StartedWebSessionResult {
        val token = newToken()
        val now = clock.instant()
        val session =
            WebSession(
                id = newId(),
                userId = command.userId.value,
                tokenHash = token.hash(),
                browser = WebSession.browserOf(command.userAgent),
                createdAt = now,
                lastUsedAt = now,
            )
        repository.insert(session)
        activity.recordUse(command.userId, now)
        return StartedWebSessionResult(token, session)
    }
}

data class StartWebSessionCommand(
    val userId: UserId,
    val userAgent: String?,
)

data class StartedWebSessionResult(
    val token: SessionToken,
    val session: WebSession,
)
