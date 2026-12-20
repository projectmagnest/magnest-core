package io.projectmagnest.core.auth.adapter.inbound.rest

import io.projectmagnest.core.auth.application.usecase.ChangePasswordCommand
import io.projectmagnest.core.auth.application.usecase.ChangePasswordUseCase
import io.projectmagnest.core.auth.application.usecase.ResetPasswordWithLinkCommand
import io.projectmagnest.core.auth.application.usecase.ResetPasswordWithLinkUseCase
import io.projectmagnest.core.openapi.auth.api.PasswordApi
import io.projectmagnest.core.openapi.auth.model.ChangePasswordRequest
import io.projectmagnest.core.openapi.auth.model.ResetLinkInfo
import io.projectmagnest.core.openapi.auth.model.ResetLinkRequest
import io.projectmagnest.core.openapi.auth.model.ResetPasswordRequest
import jakarta.servlet.http.HttpServletRequest
import org.springframework.http.CacheControl
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.RestController

/**
 * Changing the signed-in user's password; this browser stays signed in, all others are signed out (CORE-AUTH-9).
 * Setting a new one with a reset link (public); the user is signed out everywhere (CORE-AUTH-10).
 */
@RestController
class PasswordController(
    private val changePassword: ChangePasswordUseCase,
    private val resetPassword: ResetPasswordWithLinkUseCase,
    private val request: HttpServletRequest,
) : PasswordApi {
    override fun changePassword(changePasswordRequest: ChangePasswordRequest): ResponseEntity<Unit> {
        val principal = currentPrincipal()
        changePassword.execute(
            ChangePasswordCommand(
                userId = principal.user.id.value,
                currentPassword = changePasswordRequest.currentPassword,
                newPassword = changePasswordRequest.newPassword,
                currentSessionId = principal.sessionId,
                clientAddress = request.remoteAddr,
            ),
        )
        return ResponseEntity.noContent().build()
    }

    override fun checkResetLink(resetLinkRequest: ResetLinkRequest): ResponseEntity<ResetLinkInfo> {
        val link = resetPassword.check(resetLinkRequest.token, request.isSecure)
        return ResponseEntity
            .ok()
            .cacheControl(CacheControl.noStore())
            .body(ResetLinkInfo(username = link.username, secondFactorEnabled = link.secondFactorEnabled))
    }

    override fun resetPassword(resetPasswordRequest: ResetPasswordRequest): ResponseEntity<Unit> {
        resetPassword.execute(
            ResetPasswordWithLinkCommand(
                token = resetPasswordRequest.token,
                newPassword = resetPasswordRequest.newPassword,
                secureConnection = request.isSecure,
            ),
        )
        return ResponseEntity.noContent().build()
    }
}
