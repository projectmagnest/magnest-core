package io.projectmagnest.core.setup.adapter.outbound.users

import io.projectmagnest.core.setup.application.port.FirstAdminCreator
import io.projectmagnest.core.users.api.NewAccount
import io.projectmagnest.core.users.api.UserSummary
import io.projectmagnest.core.users.api.UsersFacade
import org.springframework.stereotype.Component

/** Reaches the users context through its facade. */
@Component
class UsersFacadeFirstAdminCreator(
    private val users: UsersFacade,
) : FirstAdminCreator {
    override fun create(account: NewAccount): UserSummary = users.createFirstAdmin(account)
}
