package io.projectmagnest.core.storage.adapter.inbound.schedule

import io.projectmagnest.core.storage.application.usecase.CleanUpStorageUseCase
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component

/**
 * Runs [CleanUpStorageUseCase] once a day (`magnest.storage.cleanup-cron`, default 03:50 server time): temporary
 * uploads left behind, files without a row and files no item uses any more. Scheduling is switched on in `:app`.
 */
@Component
class StorageCleanupJob(
    private val cleanUp: CleanUpStorageUseCase,
) {
    @Scheduled(cron = "\${magnest.storage.cleanup-cron:0 50 3 * * *}")
    fun run() {
        cleanUp.execute()
    }
}
