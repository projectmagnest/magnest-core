package io.projectmagnest.core.users.adapter.inbound.schedule

import io.projectmagnest.core.users.application.usecase.ResetLinksUseCase
import org.slf4j.LoggerFactory
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component

/**
 * Removes reset links a week after they expired, once a day (`magnest.users.cleanup-cron`, default 03:40 server
 * time). Scheduling is switched on by the application; component tests call the use case directly.
 */
@Component
class ResetLinkCleanupJob(
    private val resetLinks: ResetLinksUseCase,
) {
    @Scheduled(cron = "\${magnest.users.cleanup-cron:0 40 3 * * *}")
    fun run() {
        log.info("Reset link cleanup: {} old links removed", resetLinks.cleanUp())
    }

    private companion object {
        val log = LoggerFactory.getLogger(ResetLinkCleanupJob::class.java)
    }
}
