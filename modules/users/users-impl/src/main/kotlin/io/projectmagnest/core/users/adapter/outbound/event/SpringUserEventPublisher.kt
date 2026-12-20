package io.projectmagnest.core.users.adapter.outbound.event

import io.projectmagnest.core.users.api.UserEvent
import io.projectmagnest.core.users.application.port.UserEventPublisher
import org.springframework.context.ApplicationEventPublisher
import org.springframework.stereotype.Component

/** Spring application events; listeners run synchronously in the publisher's transaction. */
@Component
class SpringUserEventPublisher(
    private val events: ApplicationEventPublisher,
) : UserEventPublisher {
    override fun publish(event: UserEvent) = events.publishEvent(event)
}
