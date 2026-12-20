package io.projectmagnest.core.users.application.usecase

import io.projectmagnest.core.users.api.UserId
import io.projectmagnest.core.users.application.port.PasswordHasher
import io.projectmagnest.core.users.application.port.UserRepository
import io.projectmagnest.core.users.domain.Password
import io.projectmagnest.core.users.domain.UserNotFoundException
import org.springframework.transaction.annotation.Transactional

/**
 * Stores a new password (CORE-AUTH-9): no rules except that it is not empty. The caller (auth) has checked the current
 * password and signs out the other sessions in the same transaction.
 */
open class SetPasswordUseCase(
    private val repository: UserRepository,
    private val passwordHasher: PasswordHasher,
) {
    @Transactional
    open fun execute(
        id: UserId,
        newPassword: String,
    ) {
        val password = Password.of(newPassword)
        if (repository.findActive(id) == null) throw UserNotFoundException()
        repository.updatePasswordHash(id, passwordHasher.hash(password))
    }
}
