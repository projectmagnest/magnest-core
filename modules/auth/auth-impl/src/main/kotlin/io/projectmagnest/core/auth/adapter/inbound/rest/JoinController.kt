package io.projectmagnest.core.auth.adapter.inbound.rest

import io.projectmagnest.core.auth.application.usecase.EndWebSessionUseCase
import io.projectmagnest.core.auth.application.usecase.JoinCommand
import io.projectmagnest.core.auth.application.usecase.JoinUseCase
import io.projectmagnest.core.openapi.auth.api.JoinApi
import io.projectmagnest.core.openapi.auth.model.InvitationInfo
import io.projectmagnest.core.openapi.auth.model.InvitationRequest
import io.projectmagnest.core.openapi.auth.model.JoinRequest
import io.projectmagnest.core.users.api.NewAccount
import jakarta.servlet.http.HttpServletRequest
import org.springframework.http.CacheControl
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.RestController

/** Joining with an invitation link (CORE-USER-2): public, the token in the body is the proof. */
@RestController
class JoinController(
    private val join: JoinUseCase,
    private val endWebSession: EndWebSessionUseCase,
    private val request: HttpServletRequest,
) : JoinApi {
    override fun checkInvitation(invitationRequest: InvitationRequest): ResponseEntity<InvitationInfo> =
        ResponseEntity
            .ok()
            .cacheControl(CacheControl.noStore())
            .body(InvitationInfo(invitedBy = join.check(invitationRequest.token, request.isSecure)))

    override fun join(joinRequest: JoinRequest): ResponseEntity<Unit> {
        val started =
            join.execute(
                JoinCommand(
                    token = joinRequest.token,
                    account =
                        NewAccount(
                            username = joinRequest.username,
                            displayName = joinRequest.displayName,
                            password = joinRequest.password,
                            email = joinRequest.email,
                        ),
                    secureConnection = request.isSecure,
                    userAgent = request.getHeader(HttpHeaders.USER_AGENT),
                ),
            )
        // A browser that was signed in as someone else ends that session; it gets the new user's cookie instead.
        endWebSession.execute(SessionCookies.read(request))
        return ResponseEntity
            .status(HttpStatus.CREATED)
            .header(HttpHeaders.SET_COOKIE, SessionCookies.issue(started.token, request.isSecure).toSetCookieHeader())
            .build()
    }
}
