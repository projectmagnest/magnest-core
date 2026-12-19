package io.projectmagnest.core.users.application.usecase

import io.projectmagnest.core.users.api.NewAccount
import io.projectmagnest.core.users.api.UserId
import io.projectmagnest.core.users.application.port.PasswordHasher
import io.projectmagnest.core.users.application.port.UserRepository
import io.projectmagnest.core.users.domain.AdminExistsException
import io.projectmagnest.core.users.domain.DisplayName
import io.projectmagnest.core.users.domain.EmailAddress
import io.projectmagnest.core.users.domain.Password
import io.projectmagnest.core.users.domain.User
import io.projectmagnest.core.users.domain.Username
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.util.UUID

/** Creates the first admin (CORE-START-3). Called by the setup context, inside its transaction. */
open class CreateFirstAdminUseCase(
    private val repository: UserRepository,
    private val passwordHasher: PasswordHasher,
    private val clock: Clock,
    private val newId: () -> UUID = UUID::randomUUID,
) {
    @Transactional
    open fun execute(account: NewAccount): User {
        val user =
            User(
                id = UserId(newId()),
                username = Username.of(account.username),
                displayName = DisplayName.of(account.displayName),
                email = EmailAddress.ofOptional(account.email),
                roles = User.FIRST_ADMIN_ROLES,
                createdAt = clock.instant(),
            )
        val password = Password.of(account.password)
        if (repository.anyAdminExists()) throw AdminExistsException()
        repository.insert(user, passwordHasher.hash(password))
        return user
    }
}
