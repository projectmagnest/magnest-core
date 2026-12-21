package io.projectmagnest.core.auth.domain

import io.projectmagnest.core.common.error.BadRequestException
import io.projectmagnest.core.common.error.ForbiddenException
import io.projectmagnest.core.common.error.UnauthenticatedException

// Errors of connecting apps and extensions (CORE-AUTH-7). The connect page shows the first six; it never redirects.

class ConnectRequestInvalidException :
    BadRequestException("auth.connect-request-invalid", "A parameter of the connect request is missing or too long.")

class ClientUnknownException : BadRequestException("auth.client-unknown", "This app is not known to the server.")

class RedirectUriInvalidException :
    BadRequestException("auth.redirect-uri-invalid", "This redirect URI is not allowed for this app.")

class PkceRequiredException :
    BadRequestException("auth.pkce-required", "A PKCE code challenge with the method S256 is required.")

class ScopeInvalidException : BadRequestException("auth.scope-invalid", "The permissions asked for are not known.")

class PlatformUnknownException : BadRequestException("auth.platform-unknown", "This platform is not known.")

/**
 * Unknown, used, expired, or for another client, redirect URI or verifier: one answer for all (RFC 6749
 * invalid_grant).
 */
class CodeInvalidException : BadRequestException("auth.code-invalid", "The code does not work.")

/**
 * The token of the request does not work: unknown, signed out, unused for 90 days, or its user was disabled or deleted.
 * One answer for all; the app shows "Sign in again" (EXT-QUEUE-5).
 */
class AppTokenInvalidException : UnauthenticatedException("auth.token-invalid", "The access token does not work.")

/** Apps and extensions may not call this endpoint, or their token lacks the permission. */
class ScopeMissingException :
    ForbiddenException("auth.scope-missing", "Apps and extensions may not do this with their permissions.")
