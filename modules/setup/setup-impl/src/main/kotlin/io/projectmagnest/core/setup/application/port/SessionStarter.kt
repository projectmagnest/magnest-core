package io.projectmagnest.core.setup.application.port

import io.projectmagnest.core.auth.api.SessionCookie
import io.projectmagnest.core.users.api.UserId

/** The auth context signs the new admin in straight away (CORE-START-3). */
fun interface SessionStarter {
    fun start(
        userId: UserId,
        userAgent: String?,
        secure: Boolean,
    ): SessionCookie
}
