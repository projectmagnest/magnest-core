package io.projectmagnest.core.auth.adapter.outbound.users

import io.projectmagnest.core.auth.application.port.UserDirectory
import io.projectmagnest.core.users.api.UserId
import io.projectmagnest.core.users.api.UserSummary
import io.projectmagnest.core.users.api.UsersFacade
import org.springframework.stereotype.Component

/** Reaches the users context through its facade. */
@Component
class UsersFacadeUserDirectory(
    private val users: UsersFacade,
) : UserDirectory {
    override fun findActiveUser(id: UserId): UserSummary? = users.findActiveUser(id)
}
