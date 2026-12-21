package io.projectmagnest.core.auth.application.usecase

import io.projectmagnest.core.auth.api.AppScope
import io.projectmagnest.core.auth.api.HttpsRequirement
import io.projectmagnest.core.auth.application.port.AccessTokenRepository
import io.projectmagnest.core.auth.application.port.AuthorizationCodeRepository
import io.projectmagnest.core.auth.application.port.UserActivity
import io.projectmagnest.core.auth.application.port.UserDirectory
import io.projectmagnest.core.auth.domain.AccessToken
import io.projectmagnest.core.auth.domain.AppTokenSecret
import io.projectmagnest.core.auth.domain.AuthorizationCode
import io.projectmagnest.core.auth.domain.AuthorizationCodeSecret
import io.projectmagnest.core.auth.domain.CodeInvalidException
import io.projectmagnest.core.auth.domain.HttpsRequiredException
import io.projectmagnest.core.auth.domain.LoginKey
import io.projectmagnest.core.auth.domain.Pkce
import io.projectmagnest.core.auth.domain.TooManySignInAttemptsException
import io.projectmagnest.core.users.api.UserId
import io.projectmagnest.core.users.api.UserSummary
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.Instant
import java.util.UUID

/**
 * Exchanges the one-time code of the connect page for the app's access token (CORE-AUTH-7, OAuth code flow with
 * PKCE). The code works once, within 60 seconds, for the client, redirect URI and code verifier it was made for.
 * Every failure is the same `auth.code-invalid`; a code used a second time also ends the token it gave the first time
 * (someone else has the code). Wrong codes are counted per network address and slowed down like passwords.
 */
open class CreateAppTokenUseCase(
    private val httpsRequirement: HttpsRequirement,
    private val codes: AuthorizationCodeRepository,
    private val tokens: AccessTokenRepository,
    private val attempts: CountFailedAttemptsUseCase,
    private val users: UserDirectory,
    private val activity: UserActivity,
    private val clock: Clock,
) {
    @Transactional(noRollbackFor = [CodeInvalidException::class, TooManySignInAttemptsException::class])
    open fun execute(command: CreateAppTokenCommand): CreatedAppTokenResult {
        if (httpsRequirement.requiresHttps() && !command.secureConnection) throw HttpsRequiredException()
        var created: CreatedAppTokenResult? = null
        attempts.attempt(LoginKey.forAppCode(), command.clientAddress) {
            created = redeem(command, clock.instant())
            created != null
        }
        return created ?: throw CodeInvalidException()
    }

    private fun redeem(
        command: CreateAppTokenCommand,
        now: Instant,
    ): CreatedAppTokenResult? {
        val code =
            AuthorizationCodeSecret
                .parse(command.code)
                ?.takeIf { command.grantType == GRANT_TYPE }
                ?.let { codes.lock(it.hash()) } ?: return null
        val user =
            if (code.usedAt != null) {
                // Sent again: someone may have intercepted it, so the token it gave ends too (RFC 6749 4.1.2).
                code.accessTokenId?.let(tokens::delete)
                null
            } else {
                users.findActiveUser(UserId(code.userId))
            }
        return if (user != null && fits(code, command, now)) issue(code, user, now) else null
    }

    private fun fits(
        code: AuthorizationCode,
        command: CreateAppTokenCommand,
        now: Instant,
    ): Boolean =
        !code.isExpired(now) &&
            code.client.id == command.clientId &&
            code.redirectUri == command.redirectUri &&
            Pkce.verifies(command.codeVerifier, code.codeChallenge)

    private fun issue(
        code: AuthorizationCode,
        user: UserSummary,
        now: Instant,
    ): CreatedAppTokenResult {
        val secret = AppTokenSecret.generate()
        val token =
            AccessToken(
                id = UUID.randomUUID(),
                userId = code.userId,
                client = code.client,
                platform = code.platform,
                scopes = code.scopes,
                tokenHash = secret.hash(),
                createdAt = now,
                lastUsedAt = now,
            )
        tokens.insert(token)
        codes.markUsed(code.codeHash, now, token.id)
        activity.recordUse(user.id, now)
        return CreatedAppTokenResult(secret, token.id, AppScope.entries.filter { it in token.scopes }, user)
    }

    companion object {
        const val GRANT_TYPE = "authorization_code"
    }
}

data class CreateAppTokenCommand(
    val grantType: String,
    val code: String,
    val redirectUri: String,
    val clientId: String,
    val codeVerifier: String,
    val secureConnection: Boolean,
    val clientAddress: String,
) {
    override fun toString(): String = "CreateAppTokenCommand(clientId=$clientId, redirectUri=$redirectUri)"
}

data class CreatedAppTokenResult(
    val secret: AppTokenSecret,
    val tokenId: UUID,
    val scopes: List<AppScope>,
    val user: UserSummary,
)
