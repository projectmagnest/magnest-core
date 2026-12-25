package io.projectmagnest.core.updates.application.usecase

import io.projectmagnest.core.updates.application.port.AdminCheck
import io.projectmagnest.core.updates.application.port.UpdateChecks
import io.projectmagnest.core.updates.application.port.UpdateRuns
import io.projectmagnest.core.updates.application.port.Updater
import io.projectmagnest.core.updates.domain.CheckState
import io.projectmagnest.core.updates.domain.UpdateAdminRequiredException
import io.projectmagnest.core.updates.domain.UpdateOffer
import io.projectmagnest.core.updates.domain.UpdateRun
import io.projectmagnest.core.updates.domain.Version
import java.time.Clock
import java.util.UUID

/** Admin › Updates and the banner (CORE-UPD-1, 2, 3, 7): what an admin sees, the daily check and "Later". */
class UpdatesOverviewUseCase(
    private val repository: UpdateChecks,
    private val runs: UpdateRuns,
    private val updater: Updater,
    private val admins: AdminCheck,
    private val check: CheckForUpdatesUseCase,
    private val clock: Clock,
    private val serverVersion: String,
) {
    fun overview(admin: UUID): UpdatesOverviewResult {
        requireAdmin(admin)
        val offer = UpdateOffer.of(Version.parseOrNull(serverVersion), repository.releases())
        val dismissed = repository.dismissedVersion(admin)?.let(Version::parseOrNull)
        return UpdatesOverviewResult(
            currentVersion = serverVersion,
            check = repository.checkState(),
            offer = offer,
            dismissed = offer != null && dismissed != null && dismissed >= offer.target.version,
            updaterInstalled = updater.status() != null,
            run = runs.latestRun(),
        )
    }

    fun changeCheck(
        admin: UUID,
        enabled: Boolean,
    ): UpdatesOverviewResult {
        requireAdmin(admin)
        repository.changeCheckEnabled(enabled)
        return overview(admin)
    }

    fun checkNow(admin: UUID): UpdatesOverviewResult {
        requireAdmin(admin)
        check.execute(now = true)
        return overview(admin)
    }

    fun dismiss(
        admin: UUID,
        version: String,
    ) {
        requireAdmin(admin)
        if (Version.parseOrNull(version) != null) repository.dismiss(admin, version, clock.instant())
    }

    private fun requireAdmin(user: UUID) {
        if (!admins.isActiveAdmin(user)) throw UpdateAdminRequiredException()
    }
}

data class UpdatesOverviewResult(
    val currentVersion: String,
    val check: CheckState,
    val offer: UpdateOffer?,
    val dismissed: Boolean,
    val updaterInstalled: Boolean,
    val run: UpdateRun?,
)
