package io.projectmagnest.core.auth.adapter.inbound.rest

import io.projectmagnest.core.auth.application.usecase.ManageSecondFactorUseCase
import io.projectmagnest.core.auth.application.usecase.RecoveryCodesResult
import io.projectmagnest.core.auth.application.usecase.TurnOffSecondFactorCommand
import io.projectmagnest.core.openapi.auth.api.SecondFactorApi
import io.projectmagnest.core.openapi.auth.model.CodeRequest
import io.projectmagnest.core.openapi.auth.model.PasswordConfirmation
import io.projectmagnest.core.openapi.auth.model.RecoveryCodes
import io.projectmagnest.core.openapi.auth.model.SecondFactorSetup
import io.projectmagnest.core.openapi.auth.model.SecondFactorStatus
import io.projectmagnest.core.openapi.auth.model.TurnOffSecondFactorRequest
import jakarta.servlet.http.HttpServletRequest
import org.springframework.http.CacheControl
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.RestController
import java.time.ZoneOffset

/** Settings › Security: the signed-in user's second factor and recovery codes (CORE-AUTH-4, 6). */
@RestController
class SecondFactorController(
    private val secondFactor: ManageSecondFactorUseCase,
    private val request: HttpServletRequest,
) : SecondFactorApi {
    override fun getSecondFactor(): ResponseEntity<SecondFactorStatus> {
        val status = secondFactor.status(currentPrincipal().user.id.value)
        return ResponseEntity.ok(
            SecondFactorStatus(
                enabled = status.enabled,
                recoveryCodesLeft = status.recoveryCodesLeft,
                enabledAt = status.enabledAt?.atOffset(ZoneOffset.UTC),
            ),
        )
    }

    override fun startSecondFactorSetup(): ResponseEntity<SecondFactorSetup> {
        val user = currentPrincipal().user
        val setup = secondFactor.start(user.id.value, user.username)
        return noStore().body(SecondFactorSetup(secret = setup.secret, otpauthUri = setup.otpauthUri))
    }

    override fun confirmSecondFactor(codeRequest: CodeRequest): ResponseEntity<RecoveryCodes> =
        noStore().body(
            secondFactor.confirm(currentPrincipal().user.id.value, codeRequest.code, request.remoteAddr).toDto(),
        )

    override fun createRecoveryCodes(passwordConfirmation: PasswordConfirmation): ResponseEntity<RecoveryCodes> =
        noStore().body(
            secondFactor
                .createRecoveryCodes(
                    currentPrincipal().user.id.value,
                    passwordConfirmation.password,
                    request.remoteAddr,
                ).toDto(),
        )

    override fun turnOffSecondFactor(turnOffSecondFactorRequest: TurnOffSecondFactorRequest): ResponseEntity<Unit> {
        secondFactor.turnOff(
            TurnOffSecondFactorCommand(
                userId = currentPrincipal().user.id.value,
                password = turnOffSecondFactorRequest.password,
                appCode = turnOffSecondFactorRequest.code,
                recoveryCode = turnOffSecondFactorRequest.recoveryCode,
                clientAddress = request.remoteAddr,
            ),
        )
        return ResponseEntity.noContent().build()
    }

    /** Secrets and recovery codes must not stay in any cache. */
    private fun noStore() = ResponseEntity.ok().cacheControl(CacheControl.noStore())

    private fun RecoveryCodesResult.toDto() = RecoveryCodes(codes = codes)
}
