package io.projectmagnest.core.users.application.port

import io.projectmagnest.core.users.api.UserEvent

/** Tells other contexts what happened to an account, inside the current transaction. */
fun interface UserEventPublisher {
    fun publish(event: UserEvent)
}
