package io.projectmagnest.core.auth.adapter.inbound.rest

import io.projectmagnest.core.auth.application.usecase.CompleteSignInCommand
import io.projectmagnest.core.auth.application.usecase.CompleteSignInUseCase
import io.projectmagnest.core.auth.application.usecase.EndWebSessionUseCase
import io.projectmagnest.core.auth.application.usecase.ManageSecondFactorUseCase
import io.projectmagnest.core.auth.application.usecase.SeeAccountNoticesUseCase
import io.projectmagnest.core.auth.application.usecase.SignInCommand
import io.projectmagnest.core.auth.application.usecase.SignInResult
import io.projectmagnest.core.auth.application.usecase.SignInUseCase
import io.projectmagnest.core.openapi.auth.api.AuthApi
import io.projectmagnest.core.openapi.auth.model.AccountNotice
import io.projectmagnest.core.openapi.auth.model.CodeRequest
import io.projectmagnest.core.openapi.auth.model.Role
import io.projectmagnest.core.openapi.auth.model.SignInRequest
import io.projectmagnest.core.openapi.auth.model.SignInStatus
import io.projectmagnest.core.openapi.auth.model.SignedInUser
import io.projectmagnest.core.users.api.AccountNoticeKind
import jakarta.servlet.http.HttpServletRequest
import org.springframework.http.HttpHeaders
import org.springframework.http.ResponseEntity
import org.springframework.security.core.context.SecurityContextHolder
import org.springframework.web.bind.annotation.RestController
import java.util.UUID
import io.projectmagnest.core.openapi.auth.model.SignInResult as SignInResultDto
import io.projectmagnest.core.users.api.Role as UserRole

/**
 * Signing in (password, then a code if the second factor is on) and out, and "who am I". `request` is Spring's
 * request-scoped proxy of the current request.
 */
@RestController
class SessionController(
    private val signIn: SignInUseCase,
    private val completeSignIn: CompleteSignInUseCase,
    private val endWebSession: EndWebSessionUseCase,
    private val secondFactor: ManageSecondFactorUseCase,
    private val notices: SeeAccountNoticesUseCase,
    private val request: HttpServletRequest,
) : AuthApi {
    override fun signIn(signInRequest: SignInRequest): ResponseEntity<SignInResultDto> {
        val result =
            signIn.execute(
                SignInCommand(
                    login = signInRequest.login,
                    password = signInRequest.password,
                    secureConnection = request.isSecure,
                    clientAddress = request.remoteAddr,
                    userAgent = request.getHeader(HttpHeaders.USER_AGENT),
                ),
            )
        return when (result) {
            is SignInResult.SignedIn -> {
                signedIn(result)
            }

            is SignInResult.SecondFactorRequired -> {
                ResponseEntity
                    .ok()
                    .header(HttpHeaders.SET_COOKIE, SignInCookies.issue(result.token, request.isSecure))
                    .body(SignInResultDto(status = SignInStatus.SECOND_FACTOR_REQUIRED))
            }
        }
    }

    override fun signInWithSecondFactor(codeRequest: CodeRequest): ResponseEntity<SignInResultDto> =
        complete(codeRequest.code, CompleteSignInCommand.Method.APP)

    override fun signInWithRecoveryCode(codeRequest: CodeRequest): ResponseEntity<SignInResultDto> =
        complete(codeRequest.code, CompleteSignInCommand.Method.RECOVERY)

    private fun complete(
        code: String,
        method: CompleteSignInCommand.Method,
    ): ResponseEntity<SignInResultDto> =
        signedIn(
            completeSignIn.execute(
                CompleteSignInCommand(
                    pendingToken = SignInCookies.read(request),
                    code = code,
                    method = method,
                    secureConnection = request.isSecure,
                    clientAddress = request.remoteAddr,
                    userAgent = request.getHeader(HttpHeaders.USER_AGENT),
                ),
            ),
        )

    private fun signedIn(result: SignInResult.SignedIn): ResponseEntity<SignInResultDto> {
        // A browser that was signed in as someone else before ends that session; it no longer has its cookie.
        endWebSession.execute(SessionCookies.read(request))
        return ResponseEntity
            .ok()
            .header(HttpHeaders.SET_COOKIE, SessionCookies.issue(result.token, request.isSecure).toSetCookieHeader())
            .header(HttpHeaders.SET_COOKIE, SignInCookies.clear(request.isSecure))
            .body(SignInResultDto(status = SignInStatus.SIGNED_IN))
    }

    override fun getCurrentSession(): ResponseEntity<SignedInUser> {
        val user = currentPrincipal().user
        return ResponseEntity.ok(
            SignedInUser(
                userId = user.id.value,
                username = user.username,
                displayName = user.displayName,
                roles = user.roles.sortedBy { it.ordinal }.map { it.toDto() },
                secondFactorEnabled = secondFactor.status(user.id.value).enabled,
                notices = notices.open(user.id).map { AccountNotice(id = it.id, kind = it.kind.toDto()) },
                secureConnection = request.isSecure,
            ),
        )
    }

    override fun markNoticeSeen(noticeId: UUID): ResponseEntity<Unit> {
        notices.markSeen(currentPrincipal().user.id, noticeId)
        return ResponseEntity.noContent().build()
    }

    override fun signOut(): ResponseEntity<Unit> {
        endWebSession.execute(SessionCookies.read(request))
        SecurityContextHolder.clearContext()
        return ResponseEntity
            .noContent()
            .header(HttpHeaders.SET_COOKIE, SessionCookies.clear(request.isSecure).toSetCookieHeader())
            .build()
    }

    private fun AccountNoticeKind.toDto(): AccountNotice.Kind =
        when (this) {
            AccountNoticeKind.PASSWORD_RESET -> AccountNotice.Kind.PASSWORD_RESET
            AccountNoticeKind.SECOND_FACTOR_OFF -> AccountNotice.Kind.SECOND_FACTOR_OFF
        }

    private fun UserRole.toDto(): Role =
        when (this) {
            UserRole.ADMIN -> Role.ADMIN
            UserRole.MEMBER -> Role.MEMBER
        }
}
