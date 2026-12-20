package io.projectmagnest.core.users

import io.projectmagnest.core.users.api.AccountAccess
import io.projectmagnest.core.users.api.UserId
import org.springframework.stereotype.Component
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap

/** Stands in for auth, which owns second factors and is not part of users' component tests. */
@Component
class FakeAccountAccess : AccountAccess {
    val since = ConcurrentHashMap<UserId, Instant>()

    override fun secondFactorSince(users: Collection<UserId>): Map<UserId, Instant> = since.filterKeys { it in users }

    override fun turnOffSecondFactor(id: UserId): Boolean = since.remove(id) != null
}
