package io.projectmagnest.core.users.adapter.inbound.schedule

import io.projectmagnest.core.users.application.usecase.ResetLinksUseCase
import io.projectmagnest.core.users.application.usecase.UserDeletionUseCase
import org.slf4j.LoggerFactory
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component

/**
 * Once a day (`magnest.users.cleanup-cron`, default 03:40 server time): removes reset links a week after they
 * expired, and accounts deleted more than 30 days ago (CORE-USER-10), each account in its own transaction, so one
 * that fails does not hold up the others; it is tried again the next day. Scheduling is switched on by the
 * application; component tests call [run] or the use cases directly.
 */
@Component
class UsersCleanupJob(
    private val resetLinks: ResetLinksUseCase,
    private val deletion: UserDeletionUseCase,
) {
    @Scheduled(cron = "\${magnest.users.cleanup-cron:0 40 3 * * *}")
    fun run() {
        log.info("Users cleanup: {} old reset links removed", resetLinks.cleanUp())
        var removed = 0
        for (id in deletion.dueForRemoval()) {
            runCatching { deletion.remove(id) }
                .onSuccess { if (it) removed++ }
                .onFailure { log.error("Users cleanup: could not remove deleted account {}", id.value, it) }
        }
        log.info("Users cleanup: {} deleted accounts removed for good", removed)
    }

    private companion object {
        val log = LoggerFactory.getLogger(UsersCleanupJob::class.java)
    }
}
