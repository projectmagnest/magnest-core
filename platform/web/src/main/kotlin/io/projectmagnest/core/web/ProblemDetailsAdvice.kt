package io.projectmagnest.core.web

import io.projectmagnest.core.common.error.BadRequestException
import io.projectmagnest.core.common.error.ConflictException
import io.projectmagnest.core.common.error.ForbiddenException
import io.projectmagnest.core.common.error.MagnestException
import io.projectmagnest.core.common.error.NotFoundException
import io.projectmagnest.core.common.error.RuleViolationException
import io.projectmagnest.core.common.error.ServerFaultException
import io.projectmagnest.core.common.error.TooManyAttemptsException
import io.projectmagnest.core.common.error.UnauthenticatedException
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.http.HttpStatusCode
import org.springframework.http.ProblemDetail
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.RestControllerAdvice
import org.springframework.web.context.request.WebRequest
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler
import java.net.URI

/**
 * Turns errors into RFC 9457 problem details as described by the `Problem` schema in
 * api-spec/src/main/openapi/common/problem.yaml: always with `type` and a stable `code`.
 *
 * - [MagnestException]s keep their own code.
 * - Spring's own request errors (unreadable body, missing field, unsupported method, ...) get `request.http-<status>`,
 *   e.g. `request.http-400`.
 *
 * Extends [ResponseEntityExceptionHandler], so it replaces Spring Boot's default problem details handler.
 */
@RestControllerAdvice
class ProblemDetailsAdvice : ResponseEntityExceptionHandler() {
    @ExceptionHandler(MagnestException::class)
    fun handle(exception: MagnestException): ResponseEntity<ProblemDetail> {
        val status = statusOf(exception)
        val problem = ProblemDetail.forStatusAndDetail(status, exception.message ?: "").completed(exception.code)
        val response = ResponseEntity.status(status)
        val retryAfter =
            when (exception) {
                is TooManyAttemptsException -> exception.retryAfter
                is ConflictException -> exception.retryAfter
                else -> null
            }
        if (retryAfter != null) {
            // Rounded up, so a client that waits exactly this long is never too early.
            val seconds =
                retryAfter
                    .plusNanos(NANOS_BELOW_ONE_SECOND)
                    .toSeconds()
                    .coerceAtLeast(1)
            problem.setProperty(RETRY_AFTER_PROPERTY, seconds)
            response.header(HttpHeaders.RETRY_AFTER, seconds.toString())
        }
        return response.body(problem)
    }

    override fun handleExceptionInternal(
        ex: Exception,
        body: Any?,
        headers: HttpHeaders,
        statusCode: HttpStatusCode,
        request: WebRequest,
    ): ResponseEntity<Any>? {
        val problem = (body as? ProblemDetail) ?: ProblemDetail.forStatus(statusCode)
        if (problem.properties?.get(CODE_PROPERTY) == null) problem.completed("request.http-${statusCode.value()}")
        return super.handleExceptionInternal(ex, problem, headers, statusCode, request)
    }

    private fun ProblemDetail.completed(code: String): ProblemDetail =
        apply {
            if (type == null) type = BLANK_TYPE
            setProperty(CODE_PROPERTY, code)
        }

    private fun statusOf(exception: MagnestException): HttpStatus =
        when (exception) {
            is BadRequestException -> HttpStatus.BAD_REQUEST
            is NotFoundException -> HttpStatus.NOT_FOUND
            is ConflictException -> HttpStatus.CONFLICT
            is RuleViolationException -> HttpStatus.UNPROCESSABLE_CONTENT
            is UnauthenticatedException -> HttpStatus.UNAUTHORIZED
            is ForbiddenException -> HttpStatus.FORBIDDEN
            is TooManyAttemptsException -> HttpStatus.TOO_MANY_REQUESTS
            is ServerFaultException -> HttpStatus.INTERNAL_SERVER_ERROR
        }

    companion object {
        const val CODE_PROPERTY = "code"
        const val RETRY_AFTER_PROPERTY = "retryAfterSeconds"
        private const val NANOS_BELOW_ONE_SECOND = 999_999_999L
        private val BLANK_TYPE = URI.create("about:blank")
    }
}
