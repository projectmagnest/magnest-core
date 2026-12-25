package io.projectmagnest.core.updates.application.usecase

import io.projectmagnest.core.updates.application.port.AdminCheck
import io.projectmagnest.core.updates.application.port.UpdateChecks
import io.projectmagnest.core.updates.application.port.UpdateRuns
import io.projectmagnest.core.updates.application.port.Updater
import io.projectmagnest.core.updates.domain.NotOfferedException
import io.projectmagnest.core.updates.domain.UpdateAdminRequiredException
import io.projectmagnest.core.updates.domain.UpdateAlreadyRunningException
import io.projectmagnest.core.updates.domain.UpdateOffer
import io.projectmagnest.core.updates.domain.UpdateRun
import io.projectmagnest.core.updates.domain.UpdateRun.Errors
import io.projectmagnest.core.updates.domain.UpdaterMissingException
import io.projectmagnest.core.updates.domain.UpdaterRefusedException
import io.projectmagnest.core.updates.domain.UpdaterUnreachableException
import io.projectmagnest.core.updates.domain.Version
import org.slf4j.LoggerFactory
import java.time.Clock
import java.util.UUID

/**
 * "Update now" (CORE-UPD-4): only an admin, only to the version offered (a published release newer than this one),
 * only with the updater, and only one at a time. It records the run and asks the updater to download; the rest
 * happens in [AdvanceUpdateRunUseCase] while Magnest keeps running.
 */
class StartUpdateUseCase(
    private val checks: UpdateChecks,
    private val repository: UpdateRuns,
    private val updater: Updater,
    private val admins: AdminCheck,
    private val clock: Clock,
    private val serverVersion: String,
    private val newId: () -> UUID = UUID::randomUUID,
) {
    fun execute(
        admin: UUID,
        version: String,
    ): UpdateRun {
        requireAllowed(admin, version)
        val run = UpdateRun(newId(), serverVersion, version, admin, clock.instant(), UpdateRun.State.DOWNLOADING)
        if (!repository.insertRun(run)) throw UpdateAlreadyRunningException()
        log.info("Updating Magnest from {} to {}, started by {}", serverVersion, version, admin)
        return try {
            updater.download(run.id, version)
            run
        } catch (e: UpdaterRefusedException) {
            run.fail(Errors.DOWNLOAD_FAILED, clock.instant(), listOfNotNull(e.message)).also(repository::saveRun)
        } catch (e: UpdaterUnreachableException) {
            run.fail(Errors.UPDATER_UNREACHABLE, clock.instant(), listOfNotNull(e.message)).also(repository::saveRun)
        }
    }

    private fun requireAllowed(
        admin: UUID,
        version: String,
    ) {
        val offer = UpdateOffer.of(Version.parseOrNull(serverVersion), checks.releases())
        val refusal =
            when {
                !admins.isActiveAdmin(admin) -> UpdateAdminRequiredException()
                offer == null || offer.target.version.toString() != version -> NotOfferedException(version)
                updater.status() == null -> UpdaterMissingException()
                else -> null
            }
        refusal?.let { throw it }
    }

    private companion object {
        private val log = LoggerFactory.getLogger(StartUpdateUseCase::class.java)
    }
}
