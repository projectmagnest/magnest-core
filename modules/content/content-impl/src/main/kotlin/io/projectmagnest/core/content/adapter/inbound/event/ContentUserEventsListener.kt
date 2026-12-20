package io.projectmagnest.core.content.adapter.inbound.event

import io.projectmagnest.core.content.application.usecase.PurgeContentUseCase
import io.projectmagnest.core.users.api.UserPurged
import org.springframework.context.event.EventListener
import org.springframework.stereotype.Component

/** An account removed for good takes its items and collections with it (CORE-USER-10), in the same transaction. */
@Component
class ContentUserEventsListener(
    private val purge: PurgeContentUseCase,
) {
    @EventListener
    fun onUserPurged(event: UserPurged) = purge.purgeOwner(event.userId.value)
}
