package io.projectmagnest.core.updates.application.usecase

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import java.time.Duration

@Tag("CORE-UPD-1")
@Tag("CORE-UPD-2")
class CheckForUpdatesUseCaseTest {
    private val source = FakeReleaseSource(listOf(release("0.1.0-alpha.3")))
    private val repository = InMemoryUpdatesRepository()
    private val clock = MutableClock()

    private fun check(version: String = "0.1.0-alpha.2") = CheckForUpdatesUseCase(source, repository, clock, version)

    @Test
    fun `asks once a day and keeps the releases`() {
        check().execute(now = false) shouldBe true
        repository.releases shouldBe listOf(release("0.1.0-alpha.3"))
        repository.state.lastCheckedAt shouldBe clock.now

        clock.now = clock.now.plus(Duration.ofHours(23))
        check().execute(now = false) shouldBe false
        clock.now = clock.now.plus(Duration.ofHours(1))
        check().execute(now = false) shouldBe true
        source.calls shouldBe 2
    }

    @Test
    fun `check now works also while the daily check is off`() {
        repository.state = repository.state.copy(enabled = false)

        check().execute(now = false) shouldBe false
        check().execute(now = true) shouldBe true
        source.calls shouldBe 1
    }

    @Test
    fun `an unreachable GitHub is recorded and keeps the releases from before`() {
        check().execute(now = true)
        source.unavailable = true

        check().execute(now = true)

        repository.state.lastCheckFailed shouldBe true
        repository.releases shouldBe listOf(release("0.1.0-alpha.3"))
    }

    @Test
    fun `a development build never checks`() {
        check("dev").execute(now = true) shouldBe false
        source.calls shouldBe 0
    }
}
