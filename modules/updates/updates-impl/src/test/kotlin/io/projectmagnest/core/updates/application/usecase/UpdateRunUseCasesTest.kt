package io.projectmagnest.core.updates.application.usecase

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.projectmagnest.core.updates.domain.NotOfferedException
import io.projectmagnest.core.updates.domain.UpdateAdminRequiredException
import io.projectmagnest.core.updates.domain.UpdateAlreadyRunningException
import io.projectmagnest.core.updates.domain.UpdateRun
import io.projectmagnest.core.updates.domain.UpdateRun.Errors
import io.projectmagnest.core.updates.domain.UpdateRun.State
import io.projectmagnest.core.updates.domain.UpdaterMissingException
import io.projectmagnest.core.updates.domain.UpdaterStatus
import io.projectmagnest.core.updates.domain.UpdaterStatus.Phase
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import java.time.Duration
import java.util.UUID

/** "Update now" and its steps, as the old version and the new version see them (CORE-UPD-4 to 8). */
class UpdateRunUseCasesTest {
    private val admin = UUID.randomUUID()
    private val repository = InMemoryUpdatesRepository().apply { releases = listOf(release("0.1.0-alpha.3")) }
    private val updater = FakeUpdater()
    private val gate = FakeGate()
    private val copies = FakeCopies().also { it.gate = gate }
    private val clock = MutableClock()

    private fun start(version: String = "0.1.0-alpha.3") =
        StartUpdateUseCase(
            repository,
            repository,
            updater,
            { it == admin },
            clock,
            "0.1.0-alpha.2",
        ).execute(admin, version)

    /** The use case of the version that runs now. */
    private fun advance(serverVersion: String = "0.1.0-alpha.2") =
        AdvanceUpdateRunUseCase(repository, updater, copies, gate, clock, serverVersion).execute()

    private fun run(): UpdateRun = repository.runs.single()

    @Test
    @Tag("CORE-UPD-4")
    fun `downloads first while Magnest keeps running`() {
        val run = start()

        run.state shouldBe State.DOWNLOADING
        updater.downloads shouldBe listOf("0.1.0-alpha.3")
        advance()
        run().state shouldBe State.DOWNLOADING
        gate.refused shouldBe false
        copies.made shouldBe 0
    }

    @Test
    @Tag("CORE-UPD-4")
    @Tag("CORE-UPD-8")
    fun `when the download is done, makes the copy with changes refused, then switches`() {
        val run = start()
        updater.report(Phase.DOWNLOADED, run.id)

        advance()

        copies.refusedDuringCopy shouldBe true
        updater.switches shouldBe listOf("0.1.0-alpha.3" to "20261225T120000Z_0.1.0-alpha.2")
        run().state shouldBe State.RESTARTING
        run().copyId shouldBe "20261225T120000Z_0.1.0-alpha.2"
        gate.refused shouldBe true
    }

    @Test
    @Tag("CORE-UPD-8")
    fun `a copy that cannot be made stops the update and says why`() {
        val run = start()
        updater.report(Phase.DOWNLOADED, run.id)
        copies.failWith = "backup.not-enough-space"

        advance()

        run().state shouldBe State.FAILED
        run().errorCode shouldBe "backup.not-enough-space"
        updater.switches shouldBe emptyList()
        gate.refused shouldBe false
    }

    @Test
    @Tag("CORE-UPD-5")
    fun `the new version reports success`() {
        val run = start()
        updater.report(Phase.DOWNLOADED, run.id)
        advance()
        updater.report(Phase.SUCCEEDED, run.id)

        advance(serverVersion = "0.1.0-alpha.3")

        run().state shouldBe State.SUCCEEDED
        run().finishedAt shouldBe clock.now
    }

    @Test
    @Tag("CORE-UPD-6")
    fun `the old version, back with the copy, shows the failure with the new version's log`() {
        val run = start()
        updater.report(Phase.DOWNLOADED, run.id)
        advance()
        // The copy was made while the run was "copying": that is what the old version finds after the restore.
        repository.saveRun(run().copy(state = State.COPYING, copyId = null))
        updater.report(Phase.ROLLED_BACK, run.id, listOf("12:04:39 Database update failed"))

        advance()

        run().state shouldBe State.FAILED
        run().errorCode shouldBe Errors.NOT_STARTED
        run().details shouldBe listOf("12:04:39 Database update failed")
    }

    @Test
    @Tag("CORE-UPD-6")
    fun `a server stopped while copying, before any switch, records an interrupted update`() {
        val run = start()
        repository.saveRun(run.moveTo(State.COPYING))
        updater.report(Phase.DOWNLOADED, run.id)

        advance()

        run().errorCode shouldBe Errors.INTERRUPTED
    }

    @Test
    @Tag("CORE-UPD-4")
    fun `a failed download stops the update`() {
        val run = start()
        updater.status = UpdaterStatus(Phase.FAILED, run.id, "updater.pull-failed", listOf("manifest unknown"))

        advance()

        run().state shouldBe State.FAILED
        run().errorCode shouldBe Errors.DOWNLOAD_FAILED
        run().details shouldBe listOf("updater.pull-failed", "manifest unknown")
    }

    @Test
    @Tag("CORE-UPD-4")
    fun `a refused switch allows changes again`() {
        val run = start()
        updater.report(Phase.DOWNLOADED, run.id)
        updater.refuse = "updater.copy-invalid"

        advance()

        run().errorCode shouldBe Errors.SWITCH_REFUSED
        gate.refused shouldBe false
    }

    @Test
    @Tag("CORE-UPD-6")
    fun `an updater that stopped answering ends the update after a while`() {
        start()
        updater.installed = false
        advance()
        run().state shouldBe State.DOWNLOADING

        clock.now = clock.now.plus(Duration.ofMinutes(3))
        advance()

        run().errorCode shouldBe Errors.UPDATER_UNREACHABLE
    }

    @Test
    @Tag("CORE-UPD-4")
    fun `only admins, only the version offered, only with the updater, one at a time`() {
        shouldThrow<UpdateAdminRequiredException> {
            StartUpdateUseCase(
                repository,
                repository,
                updater,
                { false },
                clock,
                "0.1.0-alpha.2",
            ).execute(admin, "0.1.0-alpha.3")
        }
        shouldThrow<NotOfferedException> { start("0.1.0-alpha.2") }
        shouldThrow<NotOfferedException> { start("9.9.9") }
        updater.installed = false
        shouldThrow<UpdaterMissingException> { start() }
        updater.installed = true

        start()
        shouldThrow<UpdateAlreadyRunningException> { start() }
    }

    @Test
    @Tag("CORE-UPD-4")
    fun `a refused download ends the run at once`() {
        updater.refuse = "updater.busy"

        start().errorCode shouldBe Errors.DOWNLOAD_FAILED
        repository.unfinishedRun() shouldBe null
    }

    @Test
    @Tag("CORE-UPD-5")
    fun `everyone sees that an update runs`() {
        val state = GetUpdateStateUseCase(repository, gate)
        state.updating() shouldBe false

        start()

        state.updating() shouldBe true
    }
}
