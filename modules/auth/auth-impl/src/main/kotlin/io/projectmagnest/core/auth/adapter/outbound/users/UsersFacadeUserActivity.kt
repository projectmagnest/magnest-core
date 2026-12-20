package io.projectmagnest.core.auth.adapter.outbound.users

import io.projectmagnest.core.auth.application.port.UserActivity
import io.projectmagnest.core.users.api.UserId
import io.projectmagnest.core.users.api.UsersFacade
import org.springframework.stereotype.Component
import java.time.Instant

/** Reaches the users context through its facade. */
@Component
class UsersFacadeUserActivity(
    private val users: UsersFacade,
) : UserActivity {
    override fun recordUse(
        id: UserId,
        at: Instant,
    ) = users.recordUse(id, at)
}
