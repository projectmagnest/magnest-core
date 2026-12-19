package io.projectmagnest.core.auth

import io.projectmagnest.core.users.api.NewAccount
import io.projectmagnest.core.users.api.UserId
import io.projectmagnest.core.users.api.UserSummary
import io.projectmagnest.core.users.api.UsersFacade
import org.springframework.stereotype.Component
import java.util.concurrent.ConcurrentHashMap

/** The users context is not on the classpath of auth's component tests; tests put users in here. */
@Component
class FakeUsersFacade : UsersFacade {
    val activeUsers = ConcurrentHashMap<UserId, UserSummary>()

    override fun createFirstAdmin(account: NewAccount): UserSummary = throw UnsupportedOperationException()

    override fun findActiveUser(id: UserId): UserSummary? = activeUsers[id]
}
