package io.projectmagnest.core.auth.application.port

import io.projectmagnest.core.users.api.UserId
import io.projectmagnest.core.users.api.UserSummary

/** The users context, as far as auth needs it. */
fun interface UserDirectory {
    /** The user if it may use Magnest; `null` if it is unknown, disabled or deleted. */
    fun findActiveUser(id: UserId): UserSummary?
}
