package io.projectmagnest.core.users.adapter.inbound.facade

import io.projectmagnest.core.users.api.NewAccount
import io.projectmagnest.core.users.api.UserId
import io.projectmagnest.core.users.api.UserSummary
import io.projectmagnest.core.users.api.UsersFacade
import io.projectmagnest.core.users.application.usecase.CreateFirstAdminUseCase
import io.projectmagnest.core.users.application.usecase.FindActiveUserUseCase
import io.projectmagnest.core.users.domain.User
import org.springframework.stereotype.Component

/** Implements the users context's public facade for other contexts. */
@Component
class UsersFacadeAdapter(
    private val createFirstAdmin: CreateFirstAdminUseCase,
    private val findActiveUser: FindActiveUserUseCase,
) : UsersFacade {
    override fun createFirstAdmin(account: NewAccount): UserSummary = createFirstAdmin.execute(account).toSummary()

    override fun findActiveUser(id: UserId): UserSummary? = findActiveUser.execute(id)?.toSummary()

    private fun User.toSummary() = UserSummary(id, username.value, displayName.value, roles)
}
