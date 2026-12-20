package io.projectmagnest.core.auth.application.usecase

import io.projectmagnest.core.auth.api.HttpsRequirement
import io.projectmagnest.core.auth.application.port.PasswordChecker
import io.projectmagnest.core.auth.application.port.PendingSignInRepository
import io.projectmagnest.core.auth.application.port.SecondFactorRepository
import io.projectmagnest.core.auth.domain.HttpsRequiredException
import io.projectmagnest.core.auth.domain.LoginKey
import io.projectmagnest.core.auth.domain.PendingSignIn
import io.projectmagnest.core.auth.domain.SessionToken
import io.projectmagnest.core.auth.domain.WrongLoginException
import io.projectmagnest.core.users.api.UserSummary
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.util.UUID

/**
 * Signs a browser in with a login and a password (CORE-AUTH-1), slowed down after wrong attempts (CORE-AUTH-2).
 *
 * Order matters: the HTTPS rule first, then the wait, and only then the password, so a blocked guess learns nothing.
 * Wrong attempts are counted per account (or typed login, if there is no such account) and network address, so a
 * stranger elsewhere cannot lock the owner out, and nobody already signed in is affected. With a second factor on,
 * a right password only opens the code step (CORE-AUTH-5).
 */
open class SignInUseCase(
    private val httpsRequirement: HttpsRequirement,
    private val passwords: PasswordChecker,
    private val attempts: CountFailedAttemptsUseCase,
    private val secondFactors: SecondFactorRepository,
    private val pendingSignIns: PendingSignInRepository,
    private val startWebSession: StartWebSessionUseCase,
    private val clock: Clock,
    private val newId: () -> UUID = UUID::randomUUID,
    private val newToken: () -> SessionToken = SessionToken::generate,
) {
    /** A wrong password must still be counted: that write is kept although the call ends with an exception. */
    @Transactional(noRollbackFor = [WrongLoginException::class])
    open fun execute(command: SignInCommand): SignInResult {
        if (httpsRequirement.requiresHttps() && !command.secureConnection) throw HttpsRequiredException()
        val key =
            passwords.findAccountId(command.login)?.let(LoginKey::forAccount)
                ?: LoginKey.forUnknownLogin(command.login)
        var user: UserSummary? = null
        attempts.attempt(key, command.clientAddress) {
            user = passwords.checkPassword(command.login, command.password)
            user != null
        }
        val signedIn = user ?: throw WrongLoginException()
        if (secondFactors.find(signedIn.id.value)?.enabled == true) return askForSecondFactor(signedIn)
        val started = startWebSession.execute(StartWebSessionCommand(signedIn.id, command.userAgent))
        return SignInResult.SignedIn(signedIn, started.token)
    }

    private fun askForSecondFactor(user: UserSummary): SignInResult.SecondFactorRequired {
        val token = newToken()
        val now = clock.instant()
        pendingSignIns.insert(
            PendingSignIn(newId(), user.id.value, token.hash(), now, now.plus(PendingSignIn.LIFETIME)),
        )
        return SignInResult.SecondFactorRequired(token)
    }
}

data class SignInCommand(
    val login: String,
    val password: String,
    val secureConnection: Boolean,
    val clientAddress: String,
    val userAgent: String?,
) {
    override fun toString(): String =
        "SignInCommand(login=$login, password=***, secureConnection=$secureConnection, clientAddress=$clientAddress)"
}

sealed interface SignInResult {
    /** The browser is signed in; the caller sends [token] as the session cookie. */
    data class SignedIn(
        val user: UserSummary,
        val token: SessionToken,
    ) : SignInResult

    /** The password was right; the caller sends [token] in the short-lived sign-in cookie and asks for a code. */
    data class SecondFactorRequired(
        val token: SessionToken,
    ) : SignInResult
}
