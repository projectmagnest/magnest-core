package io.projectmagnest.core.updates.adapter.inbound.schedule

import io.projectmagnest.core.updates.application.usecase.AdvanceUpdateRunUseCase
import io.projectmagnest.core.updates.application.usecase.CheckForUpdatesUseCase
import org.springframework.boot.context.event.ApplicationReadyEvent
import org.springframework.context.event.EventListener
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component

/**
 * The daily check (asked every hour, it asks GitHub once 24 hours have passed, also after the server was off) and
 * the update that runs, moved on every few seconds and once right after every start (CORE-UPD-1, 5, 6). Admin
 * commands run neither.
 */
@Component
class UpdatesJobs(
    private val check: CheckForUpdatesUseCase,
    private val advance: AdvanceUpdateRunUseCase,
) {
    @Scheduled(cron = "\${magnest.updates.check-cron:0 7 * * * *}")
    fun checkForUpdates() {
        check.execute(now = false)
    }

    @Scheduled(
        fixedDelayString = "\${magnest.updates.run-interval:2s}",
        initialDelayString = "\${magnest.updates.run-interval:2s}",
    )
    fun advanceUpdate() {
        advance.execute()
    }

    @EventListener(ApplicationReadyEvent::class, condition = NO_COMMAND)
    fun afterStart() {
        advance.execute()
        check.execute(now = false)
    }

    private companion object {
        const val NO_COMMAND = "#root.event.applicationContext.environment.getProperty('magnest.command', '') == ''"
    }
}
