package io.projectmagnest.core.auth.application.port

import io.projectmagnest.core.users.api.UserId
import java.time.Instant

/** Tells the users context when a user used Magnest, for the "last use" admins see (CORE-USER-4). */
fun interface UserActivity {
    fun recordUse(
        id: UserId,
        at: Instant,
    )
}
