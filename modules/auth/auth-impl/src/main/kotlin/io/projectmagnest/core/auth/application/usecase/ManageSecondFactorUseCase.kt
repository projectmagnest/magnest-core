package io.projectmagnest.core.auth.application.usecase

import io.projectmagnest.core.auth.application.port.RecoveryCodeRepository
import io.projectmagnest.core.auth.application.port.SecondFactorRepository
import io.projectmagnest.core.auth.application.port.SecretCipher
import io.projectmagnest.core.auth.domain.LoginKey
import io.projectmagnest.core.auth.domain.NoSecondFactorSetupException
import io.projectmagnest.core.auth.domain.RecoveryCode
import io.projectmagnest.core.auth.domain.SecondFactor
import io.projectmagnest.core.auth.domain.SecondFactorAlreadyOnException
import io.projectmagnest.core.auth.domain.SecondFactorOffException
import io.projectmagnest.core.auth.domain.Totp
import io.projectmagnest.core.auth.domain.TotpSecret
import io.projectmagnest.core.auth.domain.WrongCodeException
import io.projectmagnest.core.auth.domain.WrongPasswordException
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.Instant
import java.util.UUID

/**
 * The signed-in user's second factor in Settings › Security: add an authenticator app (CORE-AUTH-4), see and renew
 * the recovery codes (CORE-AUTH-6), turn it off again (CORE-AUTH-4). Wrong passwords and codes are counted
 * (CORE-AUTH-2), so their transactions keep the count when they end with these errors.
 */
open class ManageSecondFactorUseCase(
    private val secondFactors: SecondFactorRepository,
    private val recoveryCodes: RecoveryCodeRepository,
    private val cipher: SecretCipher,
    private val confirmPassword: ConfirmPasswordUseCase,
    private val attempts: CountFailedAttemptsUseCase,
    private val verify: VerifySecondFactorUseCase,
    private val clock: Clock,
    private val newSecret: () -> TotpSecret = TotpSecret::generate,
    private val newCodes: () -> List<RecoveryCode> = RecoveryCode::generateSet,
) {
    @Transactional(readOnly = true)
    open fun status(userId: UUID): SecondFactorStatusResult {
        val secondFactor = secondFactors.find(userId)?.takeIf { it.enabled }
        return SecondFactorStatusResult(
            enabledAt = secondFactor?.enabledAt,
            recoveryCodesLeft = if (secondFactor == null) 0 else recoveryCodes.countUnused(userId),
        )
    }

    /** A new secret, not active yet. Replaces an earlier one that was never confirmed. */
    @Transactional
    open fun start(
        userId: UUID,
        username: String,
    ): SecondFactorSetupResult {
        if (secondFactors.lock(userId)?.enabled == true) throw SecondFactorAlreadyOnException()
        val secret = newSecret()
        secondFactors.save(SecondFactor(userId, cipher.encrypt(secret.bytes), null, null, clock.instant()))
        return SecondFactorSetupResult(secret.base32(), secret.otpauthUri(username))
    }

    /** Turns it on with a first right code, and returns the first recovery codes, to be shown only now. */
    @Transactional(noRollbackFor = [WrongCodeException::class])
    open fun confirm(
        userId: UUID,
        code: String,
        clientAddress: String,
    ): RecoveryCodesResult {
        val pending = lockSetup(userId)
        val now = clock.instant()
        var step: Long? = null
        val right =
            attempts.attempt(LoginKey.forSecondFactor(userId), clientAddress) {
                step = Totp.matchingStep(cipher.decryptSecondFactor(userId, pending.encryptedSecret), code, now, null)
                step != null
            }
        if (!right) throw WrongCodeException()
        secondFactors.save(pending.copy(enabledAt = now, lastUsedStep = step))
        return newRecoveryCodes(userId)
    }

    /** The old set stops working (CORE-AUTH-6). */
    @Transactional(noRollbackFor = [WrongPasswordException::class])
    open fun createRecoveryCodes(
        userId: UUID,
        password: String,
        clientAddress: String,
    ): RecoveryCodesResult {
        if (secondFactors.find(userId)?.enabled != true) throw SecondFactorOffException()
        confirmPassword.execute(userId, password, clientAddress)
        return newRecoveryCodes(userId)
    }

    /** Needs the password and a current app code or a recovery code; the recovery codes stop working too. */
    @Transactional(noRollbackFor = [WrongPasswordException::class, WrongCodeException::class])
    open fun turnOff(command: TurnOffSecondFactorCommand) {
        if (secondFactors.find(command.userId)?.enabled != true) throw SecondFactorOffException()
        confirmPassword.execute(command.userId, command.password, command.clientAddress)
        val right =
            attempts.attempt(LoginKey.forSecondFactor(command.userId), command.clientAddress) {
                verify.check(command.userId, command.appCode, command.recoveryCode)
            }
        if (!right) throw WrongCodeException()
        recoveryCodes.deleteAll(command.userId)
        secondFactors.delete(command.userId)
    }

    /** The secret being added, locked; it must exist and not be on yet. */
    private fun lockSetup(userId: UUID): SecondFactor {
        val pending = secondFactors.lock(userId) ?: throw NoSecondFactorSetupException()
        if (pending.enabled) throw SecondFactorAlreadyOnException()
        return pending
    }

    private fun newRecoveryCodes(userId: UUID): RecoveryCodesResult {
        val codes = newCodes()
        recoveryCodes.replaceAll(userId, codes.map { it.hash() })
        return RecoveryCodesResult(codes.map { it.display })
    }
}

data class SecondFactorStatusResult(
    val enabledAt: Instant?,
    val recoveryCodesLeft: Int,
) {
    val enabled: Boolean get() = enabledAt != null
}

data class SecondFactorSetupResult(
    val secret: String,
    val otpauthUri: String,
) {
    override fun toString(): String = "SecondFactorSetupResult(***)"
}

data class RecoveryCodesResult(
    val codes: List<String>,
) {
    override fun toString(): String = "RecoveryCodesResult(${codes.size} codes)"
}

data class TurnOffSecondFactorCommand(
    val userId: UUID,
    val password: String,
    val appCode: String?,
    val recoveryCode: String?,
    val clientAddress: String,
) {
    override fun toString(): String = "TurnOffSecondFactorCommand(userId=$userId)"
}
