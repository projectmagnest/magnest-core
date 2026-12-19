package io.projectmagnest.core.auth.adapter.inbound.facade

import io.projectmagnest.core.auth.adapter.inbound.rest.SessionCookies
import io.projectmagnest.core.auth.api.SessionCookie
import io.projectmagnest.core.auth.api.WebSessionFacade
import io.projectmagnest.core.auth.application.usecase.StartWebSessionCommand
import io.projectmagnest.core.auth.application.usecase.StartWebSessionUseCase
import io.projectmagnest.core.users.api.UserId
import org.springframework.stereotype.Component

/** Implements the auth context's session facade for other contexts. */
@Component
class WebSessionFacadeAdapter(
    private val startWebSession: StartWebSessionUseCase,
) : WebSessionFacade {
    override fun startSession(
        userId: UserId,
        browser: String?,
        secure: Boolean,
    ): SessionCookie {
        val started = startWebSession.execute(StartWebSessionCommand(userId, browser))
        return SessionCookies.issue(started.token, secure)
    }
}
