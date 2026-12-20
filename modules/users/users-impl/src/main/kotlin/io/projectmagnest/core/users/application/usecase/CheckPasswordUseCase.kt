package io.projectmagnest.core.users.application.usecase

import io.projectmagnest.core.users.api.UserId
import io.projectmagnest.core.users.application.port.PasswordHasher
import io.projectmagnest.core.users.application.port.UserRepository
import io.projectmagnest.core.users.domain.Password
import io.projectmagnest.core.users.domain.User

/**
 * The password step of signing in (CORE-AUTH-1). The login is a username or an email address, ignoring case.
 * Every "no" looks the same and takes about the same time: unknown login, wrong password, disabled or deleted account.
 */
class CheckPasswordUseCase(
    private val repository: UserRepository,
    private val passwordHasher: PasswordHasher,
) {
    /** The account named by [login], active or not; `null` if there is none. */
    fun findAccountId(login: String): UserId? = repository.findCredentialsByLogin(login.trim())?.userId

    /** Whether [password] belongs to the active user [id]; costs one hash check in every case. */
    fun verify(
        id: UserId,
        password: String,
    ): Boolean {
        val credentials = repository.findCredentials(id)
        if (credentials == null || !credentials.active || password.length > Password.MAX_LENGTH) {
            passwordHasher.matchesNothing(password.take(Password.MAX_LENGTH))
            return false
        }
        return passwordHasher.matches(password, credentials.passwordHash)
    }

    fun execute(query: CheckPasswordQuery): User? {
        val credentials = repository.findCredentialsByLogin(query.login.trim())
        if (credentials == null || query.password.length > Password.MAX_LENGTH) {
            passwordHasher.matchesNothing(query.password.take(Password.MAX_LENGTH))
            return null
        }
        val matches = passwordHasher.matches(query.password, credentials.passwordHash)
        return if (matches && credentials.active) repository.findActive(credentials.userId) else null
    }
}

data class CheckPasswordQuery(
    val login: String,
    val password: String,
) {
    override fun toString(): String = "CheckPasswordQuery(login=$login, password=***)"
}
