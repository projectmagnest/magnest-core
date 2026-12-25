package io.projectmagnest.updater

import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldNotContain
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test

/** The steps of an update and what each refusal protects (updater/docs/security.md). */
@Tag("CORE-UPD-4")
class EngineTest {
    private val installation = TestInstallation()
    private val docker =
        FakeDocker().also {
            it.envVersion = { installation.env.version() }
            it.official(NEW)
        }
    private val clock = TestClock()

    /** Background work runs at once, so that every test reads like the steps happen. */
    private fun engine(ownVersion: String = OLD) =
        Engine(
            installation.store,
            installation.env,
            docker,
            installation.copies,
            clock,
            Engine.Timing(sleep = clock::sleep),
            background = { it.run() },
            ownVersion = ownVersion,
        )

    private val engine = engine()

    private fun downloaded(): Engine = engine.also { it.download(RUN, NEW).status shouldBe 202 }

    @Test
    fun `downloads both images and checks that they are official, while Magnest keeps running`() {
        downloaded().status().phase shouldBe Phase.DOWNLOADED

        docker.calls shouldBe listOf("pull ${Rules.magnestImage(NEW)}", "pull ${Rules.updaterImage(NEW)}")
        installation.envText() shouldContain "MAGNEST_VERSION=$OLD"
    }

    @Test
    fun `a failed download changes nothing`() {
        docker.pullable.clear()

        engine.download(RUN, NEW)

        engine.status().phase shouldBe Phase.FAILED
        engine.status().errorCode shouldBe "updater.pull-failed"
        engine.status().details.first() shouldContain Rules.magnestImage(NEW)
        installation.envText() shouldContain "MAGNEST_VERSION=$OLD"
    }

    @Test
    @Tag("security")
    fun `an image that is not an official Magnest image of that version is never run`() {
        docker.pullable[Rules.magnestImage(NEW)] =
            mapOf(Rules.SOURCE_LABEL to "https://github.com/someone/else", Rules.VERSION_LABEL to NEW)
        engine.download(RUN, NEW)
        engine.status().errorCode shouldBe "updater.not-official"

        docker.official(NEW)
        docker.pullable[Rules.updaterImage(NEW)] =
            mapOf(Rules.SOURCE_LABEL to Rules.SOURCE, Rules.VERSION_LABEL to "9.9.9")
        engine.download(RUN, NEW)
        engine.status().errorCode shouldBe "updater.not-official"

        engine.switchTo(RUN, NEW, COPY).code shouldBe "updater.not-downloaded"
        docker.calls shouldNotContain "up magnest"
    }

    @Test
    @Tag("security")
    fun `only newer release versions of an installed release`() {
        engine.download(RUN, OLD).code shouldBe "updater.not-newer"
        engine.download(RUN, "0.1.0-alpha.1").code shouldBe "updater.not-newer"
        engine.download(RUN, "ghcr.io/evil/image:latest").code shouldBe "updater.bad-request"
        engine.download(RUN, "$NEW;rm -rf /").code shouldBe "updater.bad-request"
        engine.download("not-a-run", NEW).code shouldBe "updater.bad-request"
        engine.download(null, null).code shouldBe "updater.bad-request"

        java.nio.file.Files
            .writeString(installation.install.resolve(".env"), "MAGNEST_VERSION=dev\n")
        engine.download(RUN, NEW).code shouldBe "updater.not-a-release"
        docker.calls shouldBe emptyList()
    }

    @Test
    fun `an update starts when the version line has a comment, and keeps it`() {
        commentOnVersion()

        downloaded().switchTo(RUN, NEW, COPY).status shouldBe 202

        engine.status().phase shouldBe Phase.SUCCEEDED
        installation.envText() shouldBe "MAGNEST_VERSION=$NEW   # installed on 23 December\nOTHER=1\n"
    }

    @Test
    @Tag("CORE-UPD-6")
    fun `going back keeps the comment on the version line`() {
        commentOnVersion()
        docker.starts = { it == OLD }

        downloaded().switchTo(RUN, NEW, COPY)

        engine.status().phase shouldBe Phase.ROLLED_BACK
        installation.envText() shouldBe "MAGNEST_VERSION=$OLD   # installed on 23 December\nOTHER=1\n"
    }

    private fun commentOnVersion() {
        java.nio.file.Files.writeString(
            installation.install.resolve(".env"),
            "MAGNEST_VERSION=$OLD   # installed on 23 December\nOTHER=1\n",
        )
    }

    @Test
    @Tag("security")
    fun `one update at a time`() {
        val engine =
            Engine(
                installation.store,
                installation.env,
                docker,
                installation.copies,
                clock,
                background = { },
                ownVersion = OLD,
            )

        engine.download(RUN, NEW).status shouldBe 202
        engine.download(RUN, NEW).let {
            it.status shouldBe 409
            it.code shouldBe "updater.busy"
        }
    }

    @Test
    @Tag("CORE-UPD-5")
    fun `switches to the new version, waits until it is healthy, then updates itself`() {
        downloaded().switchTo(RUN, NEW, COPY).status shouldBe 202

        engine.status().phase shouldBe Phase.SUCCEEDED
        installation.envText().lines() shouldBe
            listOf("# my settings", "MAGNEST_VERSION=$NEW", "MAGNEST_INSTALLATION_TYPE=home", "")
        docker.magnest?.version shouldBe NEW
        docker.calls shouldContain "self-update ${Rules.updaterImage(NEW)}"
        installation.restoreRequest() shouldBe null
    }

    @Test
    @Tag("security")
    fun `switches only to what was downloaded for this run, with a complete copy of the running version`() {
        downloaded()

        engine.switchTo("00000000-0000-0000-0000-000000000000", NEW, COPY).code shouldBe "updater.not-downloaded"
        engine.switchTo(RUN, "0.1.0-alpha.4", COPY).code shouldBe "updater.not-downloaded"
        engine.switchTo(RUN, NEW, "../../etc").code shouldBe "updater.bad-request"
        engine.switchTo(RUN, NEW, "20261225T130000Z_0.1.0-alpha.2").code shouldBe "updater.copy-invalid"
        installation.writeCopy("20261225T140000Z_0.1.0-alpha.1", "0.1.0-alpha.1")
        engine.switchTo(RUN, NEW, "20261225T140000Z_0.1.0-alpha.1").code shouldBe "updater.copy-invalid"
        java.nio.file.Files
            .writeString(installation.backups.resolve("before-update/$COPY/data.zip"), "changed")
        engine.switchTo(RUN, NEW, COPY).code shouldBe "updater.copy-invalid"

        engine.status().phase shouldBe Phase.DOWNLOADED
        installation.envText() shouldContain "MAGNEST_VERSION=$OLD"
    }

    @Test
    @Tag("security")
    fun `refuses when compose yaml would run another image`() {
        downloaded()
        docker.composeImage = "docker.io/someone/magnest:$OLD"

        engine.switchTo(RUN, NEW, COPY).code shouldBe "updater.unexpected-image"
        installation.envText() shouldContain "MAGNEST_VERSION=$OLD"
    }

    @Test
    fun `refuses when the admin changed the version meanwhile`() {
        downloaded()
        installation.env.setVersion("0.1.0-alpha.1")

        engine.switchTo(RUN, NEW, COPY).code shouldBe "updater.installation-changed"
    }

    @Test
    @Tag("CORE-UPD-6")
    fun `a new version that does not become healthy goes back to the old version and the copy`() {
        docker.starts = { it == OLD }

        downloaded().switchTo(RUN, NEW, COPY)

        engine.status().phase shouldBe Phase.ROLLED_BACK
        engine.status().details.first() shouldContain "did not become healthy within 5 minutes"
        engine.status().details shouldContain docker.log.single()
        installation.envText() shouldContain "MAGNEST_VERSION=$OLD"
        installation.restoreRequest() shouldBe """{"copyId":"$COPY","version":"$OLD"}"""
        docker.magnest?.version shouldBe OLD
        docker.calls.filter { it.startsWith("self-update") } shouldBe emptyList()
    }

    @Test
    @Tag("CORE-UPD-6")
    fun `a compose error before the old version stopped leaves it running, without a restore`() {
        downloaded()
        docker.composeUpError = "Error response from daemon: no space left on device"

        engine.switchTo(RUN, NEW, COPY)

        engine.status().phase shouldBe Phase.ROLLED_BACK
        engine.status().details shouldContain "Error response from daemon: no space left on device"
        installation.envText() shouldContain "MAGNEST_VERSION=$OLD"
        installation.restoreRequest() shouldBe null
    }

    @Test
    @Tag("CORE-UPD-6")
    fun `a compose error after the old version stopped says that Magnest is not back`() {
        downloaded()
        docker.composeUpError = "Error response from daemon: no space left on device"
        docker.magnest = null

        engine.switchTo(RUN, NEW, COPY)

        engine.status().phase shouldBe Phase.NOT_BACK
        installation.envText() shouldContain "MAGNEST_VERSION=$OLD"
        installation.restoreRequest() shouldContain COPY
    }

    @Test
    @Tag("CORE-UPD-6")
    fun `when the old version does not come back either, says so`() {
        docker.starts = { false }

        downloaded().switchTo(RUN, NEW, COPY)

        engine.status().phase shouldBe Phase.NOT_BACK
        installation.envText() shouldContain "MAGNEST_VERSION=$OLD"
    }

    @Test
    fun `the state survives a restart of the updater`() {
        downloaded()

        engine().status() shouldBe engine.status()
    }

    @Test
    fun `a newer updater does not update itself again`() {
        downloaded()
        val engine = engine(ownVersion = NEW)
        engine.switchTo(RUN, NEW, COPY)

        docker.calls.filter { it.startsWith("self-update") } shouldBe emptyList()
    }
}
