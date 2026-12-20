package io.projectmagnest.core.auth.api

import io.projectmagnest.core.users.api.AccountPrincipal
import io.projectmagnest.core.users.api.Role
import io.projectmagnest.core.users.api.UserId
import io.projectmagnest.core.users.api.UserSummary
import java.util.UUID

/**
 * The signed-in user of a request, as the authentication principal (`@AuthenticationPrincipal MagnestPrincipal`).
 * The users context reads it as its own [AccountPrincipal].
 */
data class MagnestPrincipal(
    val user: UserSummary,
    /** The browser session of this request; `null` for requests signed in another way (app tokens, later). */
    val sessionId: UUID? = null,
) : AccountPrincipal {
    override val userId: UserId get() = user.id

    override val isAdmin: Boolean get() = Role.ADMIN in user.roles
}
