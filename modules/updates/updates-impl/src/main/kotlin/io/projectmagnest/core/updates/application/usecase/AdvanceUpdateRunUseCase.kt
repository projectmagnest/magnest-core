package io.projectmagnest.core.updates.application.usecase

import io.projectmagnest.core.updates.application.port.ChangeGate
import io.projectmagnest.core.updates.application.port.CopyBeforeUpdate
import io.projectmagnest.core.updates.application.port.UpdateRuns
import io.projectmagnest.core.updates.application.port.Updater
import io.projectmagnest.core.updates.domain.CopyFailedException
import io.projectmagnest.core.updates.domain.UpdateRun
import io.projectmagnest.core.updates.domain.UpdateRun.Errors
import io.projectmagnest.core.updates.domain.UpdateRun.State
import io.projectmagnest.core.updates.domain.UpdaterRefusedException
import io.projectmagnest.core.updates.domain.UpdaterStatus
import io.projectmagnest.core.updates.domain.UpdaterStatus.Phase
import io.projectmagnest.core.updates.domain.UpdaterUnreachableException
import org.slf4j.LoggerFactory
import java.time.Clock
import java.time.Duration
import java.util.concurrent.locks.ReentrantLock

/**
 * Moves the unfinished update on (CORE-UPD-4 to 8); called every few seconds and once after every start, so it
 * also finishes an update that this server's restart interrupted, on the old version or the new one:
 *
 * - `downloading`: when the updater has the new image, refuse changes, make the copy before the update, then ask
 *   the updater to switch (`restarting`). A failed copy stops the update and allows changes again.
 * - `copying` found by a new start: the server stopped while copying; nothing was switched unless the updater says
 *   so.
 * - `restarting`: the updater's result decides, as reported to the version that runs now.
 *
 * Changes stay refused from the copy until Magnest is stopped, so that going back to the copy loses nothing.
 */
class AdvanceUpdateRunUseCase(
    private val repository: UpdateRuns,
    private val updater: Updater,
    private val copies: CopyBeforeUpdate,
    private val gate: ChangeGate,
    private val clock: Clock,
    private val serverVersion: String,
) {
    private val lock = ReentrantLock()

    fun execute() {
        if (!lock.tryLock()) return
        try {
            val run = repository.unfinishedRun() ?: return
            val status = runCatching { updater.status() }.getOrNull()?.takeIf { it.runId == run.id }
            when (run.state) {
                State.DOWNLOADING -> downloading(run, status)
                State.COPYING -> interruptedCopy(run, status)
                State.RESTARTING -> restarting(run, status)
                State.SUCCEEDED, State.FAILED -> Unit
            }
        } finally {
            lock.unlock()
        }
    }

    private fun downloading(
        run: UpdateRun,
        status: UpdaterStatus?,
    ) {
        when (status?.phase) {
            Phase.DOWNLOADED -> copyAndSwitch(run)
            Phase.FAILED -> fail(run, Errors.DOWNLOAD_FAILED, status.reasons())
            Phase.DOWNLOADING -> failIfOlderThan(run, DOWNLOAD_TIMEOUT, Errors.DOWNLOAD_FAILED)
            null -> failIfOlderThan(run, UNREACHABLE_TIMEOUT, Errors.UPDATER_UNREACHABLE)
            else -> fail(run, Errors.INTERRUPTED, status.details)
        }
    }

    private fun copyAndSwitch(run: UpdateRun) {
        repository.saveRun(run.moveTo(State.COPYING))
        gate.refuseChanges()
        val copyId =
            try {
                copies.make()
            } catch (e: CopyFailedException) {
                gate.allowChanges()
                fail(run, e.code, listOfNotNull(e.message))
                return
            }
        val switching = run.copy(state = State.RESTARTING, copyId = copyId)
        repository.saveRun(switching)
        try {
            updater.switchTo(run.id, run.to, copyId)
            log.info("The updater restarts Magnest with {} (copy before the update: {})", run.to, copyId)
        } catch (e: UpdaterRefusedException) {
            gate.allowChanges()
            fail(switching, Errors.SWITCH_REFUSED, listOfNotNull(e.message))
        } catch (e: UpdaterUnreachableException) {
            gate.allowChanges()
            fail(switching, Errors.UPDATER_UNREACHABLE, listOfNotNull(e.message))
        }
    }

    /** A copy is made only inside [copyAndSwitch]; finding the state means this server stopped during it. */
    private fun interruptedCopy(
        run: UpdateRun,
        status: UpdaterStatus?,
    ) {
        if (status != null && status.phase in AFTER_SWITCH) {
            restarting(run.moveTo(State.RESTARTING), status)
        } else {
            fail(run, Errors.INTERRUPTED)
        }
    }

    private fun restarting(
        run: UpdateRun,
        status: UpdaterStatus?,
    ) {
        when (status?.phase) {
            Phase.SUCCEEDED -> {
                if (serverVersion == run.to) {
                    repository.saveRun(run.succeed(clock.instant()))
                    log.info("Updated Magnest from {} to {}", run.from, run.to)
                } else {
                    fail(run, Errors.NOT_STARTED, status.details)
                }
            }

            // Usually a restarted old version reads this; if Compose failed before replacing it, it is this process,
            // which still refuses changes.
            Phase.ROLLED_BACK, Phase.NOT_BACK -> {
                gate.allowChanges()
                fail(run, Errors.NOT_STARTED, status.details)
            }

            Phase.FAILED -> {
                gate.allowChanges()
                fail(run, Errors.SWITCH_REFUSED, status.reasons())
            }

            Phase.INTERRUPTED, Phase.IDLE -> {
                fail(run, Errors.INTERRUPTED, status.details)
            }

            // Still working: wait for the result.
            Phase.SWITCHING, Phase.WAITING, Phase.ROLLING_BACK, Phase.DOWNLOADING, Phase.DOWNLOADED -> {}

            null -> {
                failIfOlderThan(run, RESTART_TIMEOUT, Errors.UPDATER_UNREACHABLE)
            }
        }
    }

    /** The web knows Magnest's error codes only: the updater's own code goes into the details. */
    private fun UpdaterStatus.reasons() = listOfNotNull(errorCode) + details

    private fun failIfOlderThan(
        run: UpdateRun,
        limit: Duration,
        code: String,
    ) {
        if (Duration.between(run.startedAt, clock.instant()) > limit) fail(run, code)
    }

    private fun fail(
        run: UpdateRun,
        code: String,
        details: List<String> = emptyList(),
    ) {
        repository.saveRun(run.fail(code, clock.instant(), details))
        log.warn("The update from {} to {} failed: {} {}", run.from, run.to, code, details.lastOrNull() ?: "")
    }

    private companion object {
        private val log = LoggerFactory.getLogger(AdvanceUpdateRunUseCase::class.java)
        val DOWNLOAD_TIMEOUT: Duration = Duration.ofMinutes(30)
        val UNREACHABLE_TIMEOUT: Duration = Duration.ofMinutes(2)

        /** Twice the updater's 5 minutes (new version, then going back), plus the download. */
        val RESTART_TIMEOUT: Duration = Duration.ofMinutes(45)
        val AFTER_SWITCH =
            setOf(
                Phase.SWITCHING,
                Phase.WAITING,
                Phase.SUCCEEDED,
                Phase.ROLLING_BACK,
                Phase.ROLLED_BACK,
                Phase.NOT_BACK,
            )
    }
}
