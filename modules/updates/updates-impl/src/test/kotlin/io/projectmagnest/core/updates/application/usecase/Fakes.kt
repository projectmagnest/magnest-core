package io.projectmagnest.core.updates.application.usecase

import io.projectmagnest.core.updates.application.port.ChangeGate
import io.projectmagnest.core.updates.application.port.CopyBeforeUpdate
import io.projectmagnest.core.updates.application.port.ReleaseSource
import io.projectmagnest.core.updates.application.port.UpdateChecks
import io.projectmagnest.core.updates.application.port.UpdateRuns
import io.projectmagnest.core.updates.application.port.Updater
import io.projectmagnest.core.updates.domain.CheckState
import io.projectmagnest.core.updates.domain.CopyFailedException
import io.projectmagnest.core.updates.domain.Release
import io.projectmagnest.core.updates.domain.ReleaseSourceUnavailableException
import io.projectmagnest.core.updates.domain.UpdateRun
import io.projectmagnest.core.updates.domain.UpdaterRefusedException
import io.projectmagnest.core.updates.domain.UpdaterStatus
import io.projectmagnest.core.updates.domain.Version
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.UUID

internal class MutableClock(
    var now: Instant = Instant.parse("2026-12-25T12:00:00Z"),
) : Clock() {
    override fun getZone(): ZoneId = ZoneOffset.UTC

    override fun withZone(zone: ZoneId?): Clock = this

    override fun instant(): Instant = now
}

internal fun release(version: String) =
    Release(checkNotNull(Version.parseOrNull(version)), null, "Magnest $version, API 1.3.0.")

internal class InMemoryUpdatesRepository :
    UpdateChecks,
    UpdateRuns {
    var state = CheckState(true, null, false)
    var releases = listOf<Release>()
    val dismissals = mutableMapOf<UUID, String>()
    val runs = mutableListOf<UpdateRun>()

    override fun checkState() = state

    override fun changeCheckEnabled(enabled: Boolean) {
        state = state.copy(enabled = enabled)
    }

    override fun recordCheck(
        at: Instant,
        releases: List<Release>,
    ) {
        this.releases = releases
        state = state.copy(lastCheckedAt = at, lastCheckFailed = false)
    }

    override fun recordFailedCheck(at: Instant) {
        state = state.copy(lastCheckedAt = at, lastCheckFailed = true)
    }

    override fun releases() = releases

    override fun dismissedVersion(userId: UUID) = dismissals[userId]

    override fun dismiss(
        userId: UUID,
        version: String,
        at: Instant,
    ) {
        dismissals[userId] = version
    }

    override fun insertRun(run: UpdateRun): Boolean {
        if (unfinishedRun() != null) return false
        runs += run
        return true
    }

    override fun saveRun(run: UpdateRun) {
        runs.replaceAll { if (it.id == run.id) run else it }
    }

    override fun unfinishedRun() = runs.firstOrNull { !it.state.finished }

    override fun latestRun() = runs.lastOrNull()
}

internal class FakeReleaseSource(
    var releases: List<Release> = emptyList(),
) : ReleaseSource {
    var unavailable = false
    var calls = 0

    override fun published(): List<Release> {
        calls++
        if (unavailable) throw ReleaseSourceUnavailableException("no network")
        return releases
    }
}

internal class FakeUpdater : Updater {
    var installed = true
    var status: UpdaterStatus = UpdaterStatus(UpdaterStatus.Phase.IDLE, null)
    var refuse: String? = null
    val downloads = mutableListOf<String>()
    val switches = mutableListOf<Pair<String, String>>()

    override fun status() = if (installed) status else null

    override fun download(
        runId: UUID,
        version: String,
    ) {
        refuse?.let { throw UpdaterRefusedException(it, "refused: $it") }
        downloads += version
        status = UpdaterStatus(UpdaterStatus.Phase.DOWNLOADING, runId)
    }

    override fun switchTo(
        runId: UUID,
        version: String,
        copyId: String,
    ) {
        refuse?.let { throw UpdaterRefusedException(it, "refused: $it") }
        switches += version to copyId
        status = UpdaterStatus(UpdaterStatus.Phase.SWITCHING, runId)
    }

    fun report(
        phase: UpdaterStatus.Phase,
        runId: UUID?,
        details: List<String> = emptyList(),
    ) {
        status = UpdaterStatus(phase, runId, details = details)
    }
}

internal class FakeCopies : CopyBeforeUpdate {
    var failWith: String? = null
    var made = 0

    /** What the gate said while the copy was made. */
    var refusedDuringCopy: Boolean? = null
    var gate: ChangeGate? = null

    override fun make(): String {
        refusedDuringCopy = gate?.changesRefused()
        failWith?.let { throw CopyFailedException(it, "disk full") }
        made++
        return "20261225T120000Z_0.1.0-alpha.2"
    }
}

internal class FakeGate : ChangeGate {
    var refused = false

    override fun refuseChanges() {
        refused = true
    }

    override fun allowChanges() {
        refused = false
    }

    override fun changesRefused() = refused
}
