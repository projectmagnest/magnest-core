package io.projectmagnest.core.setup.adapter.inbound.startup

import io.projectmagnest.core.setup.application.usecase.RecordFirstStartUseCase
import io.projectmagnest.core.setup.domain.InstallationSettings
import org.slf4j.LoggerFactory
import org.springframework.boot.ApplicationArguments
import org.springframework.boot.ApplicationRunner
import org.springframework.stereotype.Component

/** Runs once per start, after the database is migrated. */
@Component
class FirstStartRecorder(
    private val recordFirstStart: RecordFirstStartUseCase,
    private val settings: InstallationSettings,
) : ApplicationRunner {
    override fun run(args: ApplicationArguments) {
        val installation = recordFirstStart.execute()
        log.info(
            "Magnest installation {} ({}), first started at {}",
            installation.id,
            settings.installationType.settingValue,
            installation.firstStartedAt,
        )
    }

    private companion object {
        val log = LoggerFactory.getLogger(FirstStartRecorder::class.java)
    }
}
