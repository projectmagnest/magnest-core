package io.projectmagnest.core.setup.adapter.outbound.auth

import io.projectmagnest.core.auth.api.SessionCookie
import io.projectmagnest.core.auth.api.WebSessionFacade
import io.projectmagnest.core.setup.application.port.SessionStarter
import io.projectmagnest.core.users.api.UserId
import org.springframework.stereotype.Component

/** Reaches the auth context through its facade. */
@Component
class WebSessionFacadeSessionStarter(
    private val sessions: WebSessionFacade,
) : SessionStarter {
    override fun start(
        userId: UserId,
        userAgent: String?,
        secure: Boolean,
    ): SessionCookie = sessions.startSession(userId, userAgent, secure)
}
