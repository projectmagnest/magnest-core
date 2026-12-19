package io.projectmagnest.core.auth.api

/**
 * An HTTP endpoint that anyone may call without signing in, such as server info or the setup page.
 *
 * Every other `/api` endpoint requires a signed-in user. A module that owns a public endpoint
 * declares it as a bean of this type; the auth module collects all of them into the security rules.
 * Keep this list as short as possible.
 *
 * @property pathPattern Ant-style path pattern, e.g. `/api/v1/server/info`.
 * @property method HTTP method, or `null` for any method.
 */
data class PublicEndpoint(
    val pathPattern: String,
    val method: String? = null,
)
