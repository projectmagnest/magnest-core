package io.projectmagnest.core.auth.adapter.inbound.rest

import io.projectmagnest.core.auth.api.MagnestPrincipal
import io.projectmagnest.core.auth.application.usecase.EndWebSessionUseCase
import io.projectmagnest.core.openapi.auth.api.AuthApi
import io.projectmagnest.core.openapi.auth.model.Role
import io.projectmagnest.core.openapi.auth.model.SignedInUser
import jakarta.servlet.http.HttpServletRequest
import org.springframework.http.HttpHeaders
import org.springframework.http.ResponseEntity
import org.springframework.security.core.context.SecurityContextHolder
import org.springframework.web.bind.annotation.RestController
import io.projectmagnest.core.users.api.Role as UserRole

@RestController
class SessionController(
    private val endWebSession: EndWebSessionUseCase,
    private val request: HttpServletRequest,
) : AuthApi {
    override fun getCurrentSession(): ResponseEntity<SignedInUser> {
        val user = currentPrincipal().user
        return ResponseEntity.ok(
            SignedInUser(
                userId = user.id.value,
                username = user.username,
                displayName = user.displayName,
                roles = user.roles.sortedBy { it.ordinal }.map { it.toDto() },
                secureConnection = request.isSecure,
            ),
        )
    }

    override fun signOut(): ResponseEntity<Unit> {
        endWebSession.execute(SessionCookies.read(request))
        SecurityContextHolder.clearContext()
        return ResponseEntity
            .noContent()
            .header(HttpHeaders.SET_COOKIE, SessionCookies.clear(request.isSecure).toSetCookieHeader())
            .build()
    }

    /** Security lets only signed-in requests reach this controller. */
    private fun currentPrincipal(): MagnestPrincipal =
        SecurityContextHolder.getContext().authentication?.principal as? MagnestPrincipal
            ?: error("Signed-in request without a MagnestPrincipal")

    private fun UserRole.toDto(): Role =
        when (this) {
            UserRole.ADMIN -> Role.ADMIN
            UserRole.MEMBER -> Role.MEMBER
        }
}
