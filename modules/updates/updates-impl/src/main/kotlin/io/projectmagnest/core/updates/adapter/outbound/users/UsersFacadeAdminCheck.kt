package io.projectmagnest.core.updates.adapter.outbound.users

import io.projectmagnest.core.updates.application.port.AdminCheck
import io.projectmagnest.core.users.api.Role
import io.projectmagnest.core.users.api.UserId
import io.projectmagnest.core.users.api.UsersFacade
import org.springframework.stereotype.Component
import java.util.UUID

@Component
class UsersFacadeAdminCheck(
    private val users: UsersFacade,
) : AdminCheck {
    override fun isActiveAdmin(userId: UUID): Boolean =
        users.findActiveUser(UserId(userId))?.roles?.contains(Role.ADMIN) == true
}
