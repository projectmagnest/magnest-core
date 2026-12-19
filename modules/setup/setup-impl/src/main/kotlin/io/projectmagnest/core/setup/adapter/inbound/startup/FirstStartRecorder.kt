package io.projectmagnest.core.setup.adapter.inbound.startup

import io.projectmagnest.core.setup.application.usecase.AnnounceSetupUseCase
import io.projectmagnest.core.setup.application.usecase.RecordFirstStartUseCase
import io.projectmagnest.core.setup.application.usecase.SetupAnnouncementResult
import io.projectmagnest.core.setup.domain.InstallationSettings
import org.slf4j.LoggerFactory
import org.springframework.boot.ApplicationArguments
import org.springframework.boot.ApplicationRunner
import org.springframework.stereotype.Component

/**
 * Runs once per start, after the database is migrated: records the installation, then tells the admin in the
 * log what to do while setup is open. On a public server this is the only place the setup code appears
 * (CORE-START-4); people are told to look for the line that starts with "Setup code".
 */
@Component
class FirstStartRecorder(
    private val recordFirstStart: RecordFirstStartUseCase,
    private val announceSetup: AnnounceSetupUseCase,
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
        when (val announcement = announceSetup.execute()) {
            SetupAnnouncementResult.Completed -> {
                // Nothing to announce: the admin exists.
            }

            SetupAnnouncementResult.Open -> {
                log.info("Setup is open: open this server's address in a browser to create the admin account.")
            }

            is SetupAnnouncementResult.OpenWithCode -> {
                log.info("Setup is open. This server is public, so the setup page asks for this one-time code.")
                log.info("Setup code: {}", announcement.code)
                log.info("The code changes on every restart until the admin account exists.")
            }
        }
    }

    private companion object {
        val log = LoggerFactory.getLogger(FirstStartRecorder::class.java)
    }
}
