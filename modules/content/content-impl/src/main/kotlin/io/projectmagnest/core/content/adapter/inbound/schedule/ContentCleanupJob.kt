package io.projectmagnest.core.content.adapter.inbound.schedule

import io.projectmagnest.core.content.application.usecase.PurgeContentUseCase
import org.slf4j.LoggerFactory
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component

/**
 * Runs [PurgeContentUseCase.purgeTrash] once a day (`magnest.content.cleanup-cron`, default 03:20 server time, before
 * storage's clean-up at 03:50): items and collections 30 days in the trash are removed for good.
 */
@Component
class ContentCleanupJob(
    private val purge: PurgeContentUseCase,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    @Scheduled(cron = "\${magnest.content.cleanup-cron:0 20 3 * * *}")
    fun run() {
        val result = purge.purgeTrash()
        if (result.items + result.collections > 0) {
            log.info("Removed {} items and {} collections from the trash for good", result.items, result.collections)
        }
    }
}
