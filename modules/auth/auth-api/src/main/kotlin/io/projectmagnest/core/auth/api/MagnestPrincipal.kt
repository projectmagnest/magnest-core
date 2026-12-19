package io.projectmagnest.core.auth.api

import io.projectmagnest.core.users.api.Role
import io.projectmagnest.core.users.api.UserSummary

/**
 * The signed-in user of a request, as the authentication principal (`@AuthenticationPrincipal MagnestPrincipal`).
 */
data class MagnestPrincipal(
    val user: UserSummary,
) {
    val isAdmin: Boolean get() = Role.ADMIN in user.roles
}
