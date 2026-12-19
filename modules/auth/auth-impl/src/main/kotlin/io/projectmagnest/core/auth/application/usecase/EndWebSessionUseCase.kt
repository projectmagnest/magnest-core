package io.projectmagnest.core.auth.application.usecase

import io.projectmagnest.core.auth.application.port.WebSessionRepository
import io.projectmagnest.core.auth.domain.SessionToken
import org.springframework.transaction.annotation.Transactional

/** Signs a browser out: its session ends at once (CORE-AUTH-3). */
open class EndWebSessionUseCase(
    private val repository: WebSessionRepository,
) {
    @Transactional
    open fun execute(rawToken: String?) {
        val token = SessionToken.parse(rawToken) ?: return
        repository.findByTokenHash(token.hash())?.let { repository.delete(it.id) }
    }
}
