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
    /** The browser session of this request; `null` for requests with an app token. */
    val sessionId: UUID? = null,
    /** The app token of this request (CORE-AUTH-7); `null` for a browser. */
    val appTokenId: UUID? = null,
    /** What the app token may do; empty for a browser, which may do everything its user may. */
    val scopes: Set<AppScope> = emptySet(),
) : AccountPrincipal {
    override val userId: UserId get() = user.id

    /** Admin features are never available to apps and extensions, also when an admin connected them. */
    override val isAdmin: Boolean get() = appTokenId == null && Role.ADMIN in user.roles

    val isAppToken: Boolean get() = appTokenId != null
}
