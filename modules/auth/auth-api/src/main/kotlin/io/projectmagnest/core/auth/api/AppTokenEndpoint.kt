package io.projectmagnest.core.auth.api

/**
 * An `/api` endpoint that apps and browser extensions may call with their access token (CORE-AUTH-7).
 *
 * Requests with a token may call only the endpoints declared like this (and [PublicEndpoint]s); every other endpoint
 * answers them `403 auth.scope-missing`, so a new endpoint is closed to apps until its module opens it. A module
 * declares a bean of this type for each of its endpoints that an app needs; the auth module collects them into the
 * security rules. Web sessions are not affected.
 *
 * @property pathPattern path pattern as for [PublicEndpoint], e.g. `/api/v1/images`.
 * @property method HTTP method, e.g. `POST`.
 * @property scope the permission the token needs, or `null` for any token (the token's own endpoints).
 */
data class AppTokenEndpoint(
    val pathPattern: String,
    val method: String,
    val scope: AppScope?,
)
