package io.projectmagnest.core.auth.application.usecase

import io.projectmagnest.core.auth.application.port.RecoveryCodeRepository
import io.projectmagnest.core.auth.application.port.SecondFactorRepository
import io.projectmagnest.core.auth.application.port.SecretCipher
import io.projectmagnest.core.auth.domain.RecoveryCode
import io.projectmagnest.core.auth.domain.Totp
import java.time.Clock
import java.util.UUID

/**
 * Checks a code of a user whose second factor is on: from the authenticator app (each code once, CORE-AUTH-5) or a
 * recovery code (used up, CORE-AUTH-6). Needs the caller's transaction (row lock on the second factor).
 */
class VerifySecondFactorUseCase(
    private val secondFactors: SecondFactorRepository,
    private val recoveryCodes: RecoveryCodeRepository,
    private val cipher: SecretCipher,
    private val clock: Clock,
) {
    fun checkAppCode(
        userId: UUID,
        typed: String,
    ): Boolean {
        val secondFactor = secondFactors.lock(userId)?.takeIf { it.enabled }
        val step =
            secondFactor?.let {
                Totp.matchingStep(
                    cipher.decryptSecondFactor(userId, it.encryptedSecret),
                    typed,
                    clock.instant(),
                    it.lastUsedStep,
                )
            }
        if (secondFactor != null && step != null) secondFactors.save(secondFactor.copy(lastUsedStep = step))
        return step != null
    }

    fun useRecoveryCode(
        userId: UUID,
        typed: String,
    ): Boolean {
        val code = RecoveryCode.parse(typed)?.takeIf { secondFactors.find(userId)?.enabled == true }
        return code != null && recoveryCodes.use(userId, code.hash(), clock.instant())
    }

    /** One of the two, whichever was given; the app code wins if both are. */
    fun check(
        userId: UUID,
        appCode: String?,
        recoveryCode: String?,
    ): Boolean =
        when {
            !appCode.isNullOrBlank() -> checkAppCode(userId, appCode)
            !recoveryCode.isNullOrBlank() -> useRecoveryCode(userId, recoveryCode)
            else -> false
        }
}
