package io.projectmagnest.core.content.adapter.inbound.schedule

import io.projectmagnest.core.content.application.usecase.PurgeContentUseCase
import org.slf4j.LoggerFactory
import org.springframework.boot.context.event.ApplicationReadyEvent
import org.springframework.context.event.EventListener
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component

/**
 * Runs [PurgeContentUseCase.purgeTrash] (CORE-TRASH-5): once when the server has started, which catches up on what
 * fell due while it was switched off, and then every hour (`magnest.content.cleanup-cron`, default at minute 20).
 * Items and collections whose time in the trash is over are deleted for good, and their files released; upload keys
 * older than 90 days are forgotten ([PurgeContentUseCase.forgetOldUploadKeys]), and so are deleted sections that
 * "Undo" can no longer put back ([PurgeContentUseCase.forgetDeletedSections]).
 */
@Component
class ContentCleanupJob(
    private val purge: PurgeContentUseCase,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    /** Not for a server command (`magnest.command`), which runs no jobs, like `SchedulingConfiguration` in `:app`. */
    @EventListener(ApplicationReadyEvent::class, condition = NO_COMMAND)
    fun afterStart() = run()

    @Scheduled(cron = "\${magnest.content.cleanup-cron:0 20 * * * *}")
    fun run() {
        val result = purge.purgeTrash()
        if (result.items + result.collections > 0) {
            log.info("Removed {} items and {} collections from the trash for good", result.items, result.collections)
        }
        purge.forgetOldUploadKeys()
        purge.forgetDeletedSections()
    }

    private companion object {
        const val NO_COMMAND = "#root.event.applicationContext.environment.getProperty('magnest.command', '') == ''"
    }
}
