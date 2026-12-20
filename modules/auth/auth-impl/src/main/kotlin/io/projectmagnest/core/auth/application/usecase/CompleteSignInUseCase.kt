package io.projectmagnest.core.auth.application.usecase

import io.projectmagnest.core.auth.api.HttpsRequirement
import io.projectmagnest.core.auth.application.port.PendingSignInRepository
import io.projectmagnest.core.auth.application.port.UserDirectory
import io.projectmagnest.core.auth.domain.HttpsRequiredException
import io.projectmagnest.core.auth.domain.LoginKey
import io.projectmagnest.core.auth.domain.PendingSignIn
import io.projectmagnest.core.auth.domain.SessionToken
import io.projectmagnest.core.auth.domain.SignInExpiredException
import io.projectmagnest.core.auth.domain.WrongSignInCodeException
import io.projectmagnest.core.users.api.UserId
import org.springframework.transaction.annotation.Transactional
import java.time.Clock

/**
 * The second step of signing in (CORE-AUTH-5, 6): a code from the app or a recovery code, after a right password.
 * Wrong codes are slowed down per user and address, separately from passwords (CORE-AUTH-2).
 */
open class CompleteSignInUseCase(
    private val httpsRequirement: HttpsRequirement,
    private val pendingSignIns: PendingSignInRepository,
    private val attempts: CountFailedAttemptsUseCase,
    private val verify: VerifySecondFactorUseCase,
    private val users: UserDirectory,
    private val startWebSession: StartWebSessionUseCase,
    private val clock: Clock,
) {
    @Transactional(noRollbackFor = [WrongSignInCodeException::class])
    open fun execute(command: CompleteSignInCommand): SignInResult.SignedIn {
        if (httpsRequirement.requiresHttps() && !command.secureConnection) throw HttpsRequiredException()
        val pending = findPending(command.pendingToken)
        val right =
            attempts.attempt(LoginKey.forSecondFactor(pending.userId), command.clientAddress) {
                when (command.method) {
                    CompleteSignInCommand.Method.APP -> verify.checkAppCode(pending.userId, command.code)
                    CompleteSignInCommand.Method.RECOVERY -> verify.useRecoveryCode(pending.userId, command.code)
                }
            }
        if (!right) throw WrongSignInCodeException()
        pendingSignIns.delete(pending.id)
        return startSession(pending, command.userAgent)
    }

    /** The password step of this browser, if it is younger than 5 minutes. */
    private fun findPending(token: String?): PendingSignIn =
        SessionToken
            .parse(token)
            ?.let { pendingSignIns.findByTokenHash(it.hash()) }
            ?.takeUnless { it.isExpired(clock.instant()) }
            ?: throw SignInExpiredException()

    /** The user may have been disabled in the meantime; then signing in starts over and fails at the password. */
    private fun startSession(
        pending: PendingSignIn,
        userAgent: String?,
    ): SignInResult.SignedIn {
        val user = users.findActiveUser(UserId(pending.userId)) ?: throw SignInExpiredException()
        val started = startWebSession.execute(StartWebSessionCommand(user.id, userAgent))
        return SignInResult.SignedIn(user, started.token)
    }
}

data class CompleteSignInCommand(
    val pendingToken: String?,
    val code: String,
    val method: Method,
    val secureConnection: Boolean,
    val clientAddress: String,
    val userAgent: String?,
) {
    override fun toString(): String = "CompleteSignInCommand(method=$method, clientAddress=$clientAddress)"

    enum class Method { APP, RECOVERY }
}
