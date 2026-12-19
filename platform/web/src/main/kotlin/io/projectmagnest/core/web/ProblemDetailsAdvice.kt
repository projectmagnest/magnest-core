package io.projectmagnest.core.web

import io.projectmagnest.core.common.error.ConflictException
import io.projectmagnest.core.common.error.ForbiddenException
import io.projectmagnest.core.common.error.MagnestException
import io.projectmagnest.core.common.error.NotFoundException
import io.projectmagnest.core.common.error.RuleViolationException
import org.springframework.http.HttpStatus
import org.springframework.http.ProblemDetail
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.RestControllerAdvice

/**
 * Turns [MagnestException]s into RFC 9457 problem details with a stable `code` property,
 * as described by the `Problem` schema in api-spec/src/main/openapi/common/problem.yaml.
 */
@RestControllerAdvice
class ProblemDetailsAdvice {
    @ExceptionHandler(MagnestException::class)
    fun handle(exception: MagnestException): ProblemDetail =
        ProblemDetail.forStatusAndDetail(statusOf(exception), exception.message ?: "").apply {
            setProperty(CODE_PROPERTY, exception.code)
        }

    private fun statusOf(exception: MagnestException): HttpStatus =
        when (exception) {
            is NotFoundException -> HttpStatus.NOT_FOUND
            is ConflictException -> HttpStatus.CONFLICT
            is RuleViolationException -> HttpStatus.UNPROCESSABLE_CONTENT
            is ForbiddenException -> HttpStatus.FORBIDDEN
        }

    companion object {
        const val CODE_PROPERTY = "code"
    }
}
