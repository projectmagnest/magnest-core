package io.projectmagnest.core.users.application.usecase

import io.projectmagnest.core.users.api.UserId
import io.projectmagnest.core.users.application.port.UserRepository
import io.projectmagnest.core.users.domain.User

/** Looks up users that may use Magnest; used by the auth context for every signed-in request. */
class FindActiveUserUseCase(
    private val repository: UserRepository,
) {
    fun execute(id: UserId): User? = repository.findActive(id)

    fun byUsername(username: String): User? = repository.findActiveByUsername(username.trim())

    fun admins(): List<User> = repository.findActiveAdmins().sortedBy { it.username.value.lowercase() }
}
