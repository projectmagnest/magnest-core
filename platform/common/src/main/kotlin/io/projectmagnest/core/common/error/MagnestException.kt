package io.projectmagnest.core.common.error

import java.time.Duration

/**
 * Base for expected business errors. The REST layer turns them into RFC 9457 problem details:
 * [code] becomes the stable `code` field that clients (and the web app's translations) rely on.
 *
 * Codes are lowercase, dot separated and start with the context, e.g. `users.username-taken`.
 * Never change a published code; add a new one instead.
 */
sealed class MagnestException(
    val code: String,
    message: String,
    cause: Throwable? = null,
) : RuntimeException(message, cause) {
    init {
        require(CODE_FORMAT.matches(code)) { "Error code '$code' must match $CODE_FORMAT" }
    }

    private companion object {
        val CODE_FORMAT = Regex("^[a-z]+(\\.[a-z0-9-]+)+$")
    }
}

/** The request itself is wrong, e.g. a list position (cursor) that was not made by this listing. HTTP 400. */
open class BadRequestException(
    code: String,
    message: String,
) : MagnestException(code, message)

/** The requested thing does not exist, or the caller may not know that it exists. HTTP 404. */
open class NotFoundException(
    code: String,
    message: String,
) : MagnestException(code, message)

/**
 * The request conflicts with the current state, e.g. a taken username. HTTP 409. With [retryAfter] the conflict ends
 * by itself (another request is still working on the same thing): the answer then has a `Retry-After` header and the
 * `retryAfterSeconds` property, like [TooManyAttemptsException].
 */
open class ConflictException(
    code: String,
    message: String,
    val retryAfter: Duration? = null,
) : MagnestException(code, message)

/** The request is well-formed but breaks a business rule. HTTP 422. */
open class RuleViolationException(
    code: String,
    message: String,
) : MagnestException(code, message)

/**
 * The caller could not be signed in, e.g. a wrong login or password. HTTP 401. Not for "signed out": Spring
 * Security answers that one itself.
 */
open class UnauthenticatedException(
    code: String,
    message: String,
) : MagnestException(code, message)

/** The caller is signed in but not allowed to do this. HTTP 403. */
open class ForbiddenException(
    code: String,
    message: String,
) : MagnestException(code, message)

/**
 * Too many failed attempts from the same place; the caller has to wait [retryAfter]. HTTP 429 with a
 * `Retry-After` header and the `retryAfterSeconds` property.
 */
open class TooManyAttemptsException(
    code: String,
    message: String,
    val retryAfter: Duration,
) : MagnestException(code, message)

/**
 * The request is fine, but the server cannot answer it because of its own state, e.g. a stored value that the
 * server's secret key no longer opens. An admin has to act; the code tells the client what the user can still do.
 * HTTP 500. Not for programming errors: those stay unhandled exceptions.
 */
open class ServerFaultException(
    code: String,
    message: String,
    cause: Throwable? = null,
) : MagnestException(code, message, cause)
