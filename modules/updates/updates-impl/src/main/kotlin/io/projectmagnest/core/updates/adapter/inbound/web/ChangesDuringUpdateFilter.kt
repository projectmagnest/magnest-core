package io.projectmagnest.core.updates.adapter.inbound.web

import io.projectmagnest.core.updates.application.port.ChangeGate
import jakarta.servlet.FilterChain
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.http.HttpMethod
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.web.filter.OncePerRequestFilter

/**
 * While the copy before an update is made, every change to the server is refused with 503
 * `updates.update-in-progress` and `Retry-After`, so that going back to the copy loses nothing (CORE-UPD-8).
 * Reading still works. Apps and extensions already treat a 503 like an unreachable server and try again later.
 */
class ChangesDuringUpdateFilter(
    private val gate: ChangeGate,
) : OncePerRequestFilter() {
    override fun shouldNotFilter(request: HttpServletRequest): Boolean =
        request.method in SAFE || !request.requestURI.startsWith("/api/")

    override fun doFilterInternal(
        request: HttpServletRequest,
        response: HttpServletResponse,
        chain: FilterChain,
    ) {
        if (!gate.changesRefused()) {
            chain.doFilter(request, response)
            return
        }
        response.status = HttpStatus.SERVICE_UNAVAILABLE.value()
        response.setHeader("Retry-After", RETRY_AFTER_SECONDS.toString())
        response.contentType = MediaType.APPLICATION_PROBLEM_JSON_VALUE
        response.writer.write(
            """{"type":"about:blank","title":"Service Unavailable","status":503,""" +
                """"detail":"Magnest is being updated.","code":"$CODE"}""",
        )
    }

    companion object {
        const val CODE = "updates.update-in-progress"
        private const val RETRY_AFTER_SECONDS = 60
        private val SAFE = setOf(HttpMethod.GET.name(), HttpMethod.HEAD.name(), HttpMethod.OPTIONS.name())
    }
}
