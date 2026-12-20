package io.projectmagnest.core.auth.adapter.inbound.schedule

import io.projectmagnest.core.auth.application.usecase.CleanUpSignInDataUseCase
import org.slf4j.LoggerFactory
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component

/**
 * Runs [CleanUpSignInDataUseCase] once a day (`magnest.auth.cleanup-cron`, default 03:30 server time). Scheduling is
 * switched on by the application (`@EnableScheduling` in `:app`); component tests call the use case directly.
 */
@Component
class SignInCleanupJob(
    private val cleanUp: CleanUpSignInDataUseCase,
) {
    @Scheduled(cron = "\${magnest.auth.cleanup-cron:0 30 3 * * *}")
    fun run() {
        val result = cleanUp.execute()
        log.info(
            "Sign-in cleanup: {} unused sessions and {} old counts of wrong attempts removed",
            result.sessionsRemoved,
            result.failedSignInsRemoved,
        )
    }

    private companion object {
        val log = LoggerFactory.getLogger(SignInCleanupJob::class.java)
    }
}
