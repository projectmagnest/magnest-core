package io.projectmagnest.updater

import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test

/** The power-loss table in updater/docs/index.md, one test per row: the updater starts again in that state. */
@Tag("CORE-UPD-6")
class ResumeTest {
    private val installation = TestInstallation()
    private val docker =
        FakeDocker().also {
            it.envVersion = { installation.env.version() }
            it.official(NEW)
        }
    private val clock = TestClock()

    private fun restartIn(
        state: UpdaterState,
        ownVersion: String = OLD,
    ): Engine {
        installation.store.save(state)
        return Engine(
            installation.store,
            installation.env,
            docker,
            installation.copies,
            clock,
            Engine.Timing(sleep = clock::sleep),
            background = { it.run() },
            ownVersion = ownVersion,
        ).also { it.resume() }
    }

    private fun stateIn(phase: Phase) = UpdaterState(phase, RUN, fromVersion = OLD, toVersion = NEW, copyId = COPY)

    @Test
    fun `stopped while downloading, nothing changed`() {
        val engine = restartIn(stateIn(Phase.DOWNLOADING))

        engine.status().phase shouldBe Phase.INTERRUPTED
        installation.envText() shouldContain "MAGNEST_VERSION=$OLD"
        docker.calls shouldBe emptyList()
    }

    @Test
    fun `stopped after the download, it waits for Magnest`() {
        restartIn(stateIn(Phase.DOWNLOADED)).status().phase shouldBe Phase.DOWNLOADED
        docker.calls shouldBe emptyList()
    }

    @Test
    fun `stopped while switching, before or after writing env, it switches again`() {
        restartIn(stateIn(Phase.SWITCHING)).status().phase shouldBe Phase.SUCCEEDED
        installation.envText() shouldContain "MAGNEST_VERSION=$NEW"
    }

    @Test
    fun `stopped while waiting, it waits again with a new deadline`() {
        installation.env.setVersion(NEW)
        // Docker restarted the new container itself; it is still starting.
        docker.magnest = Docker.Container("c-new", "running", "starting", NEW)

        val engine = restartIn(stateIn(Phase.WAITING))

        engine.status().phase shouldBe Phase.SUCCEEDED
        docker.calls.first() shouldBe "up magnest"
    }

    @Test
    fun `stopped while waiting for a version that does not start, it goes back`() {
        installation.env.setVersion(NEW)
        docker.starts = { it == OLD }

        val engine = restartIn(stateIn(Phase.WAITING))

        engine.status().phase shouldBe Phase.ROLLED_BACK
        installation.restoreRequest() shouldContain COPY
    }

    @Test
    fun `stopped while going back, it goes back again`() {
        installation.env.setVersion(NEW)
        docker.magnest = Docker.Container("c-new", "restarting", null, NEW)

        val engine = restartIn(stateIn(Phase.ROLLING_BACK))

        engine.status().phase shouldBe Phase.ROLLED_BACK
        installation.envText() shouldContain "MAGNEST_VERSION=$OLD"
        installation.restoreRequest() shouldContain COPY
    }

    @Test
    fun `stopped after the old version came back, it does not ask for a second restore`() {
        docker.magnest = Docker.Container("c-old", "running", "healthy", OLD)

        val engine = restartIn(stateIn(Phase.ROLLING_BACK))

        engine.status().phase shouldBe Phase.ROLLED_BACK
        installation.restoreRequest() shouldBe null
        docker.calls shouldBe emptyList()
    }

    @Test
    fun `stopped before it updated itself, the old updater tries again`() {
        docker.images.putAll(docker.pullable)

        restartIn(stateIn(Phase.SUCCEEDED), ownVersion = OLD)

        docker.calls shouldBe listOf("self-update ${Rules.updaterImage(NEW)}")
    }

    @Test
    fun `the new updater finds the update done`() {
        docker.images.putAll(docker.pullable)

        restartIn(stateIn(Phase.SUCCEEDED), ownVersion = NEW).status().phase shouldBe Phase.SUCCEEDED
        docker.calls shouldBe emptyList()
    }

    @Test
    fun `a damaged state file counts as interrupted`() {
        java.nio.file.Files
            .writeString(installation.stateDir.resolve("state.json"), "{\"phase\":")

        StateStore(installation.stateDir).load().phase shouldBe Phase.INTERRUPTED
    }
}
