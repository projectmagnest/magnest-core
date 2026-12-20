package io.projectmagnest.core.users.api

/**
 * The signed-in user of a request as the users context sees it, read with `@AuthenticationPrincipal` or from the
 * security context. The auth context's principal implements it: users cannot use `auth-api` (auth already uses
 * users, rule A12), so the dependency is turned around here.
 */
interface AccountPrincipal {
    val userId: UserId

    /** Whether the user has the Admin role at the time of this request (roles are read on every request). */
    val isAdmin: Boolean
}
