package io.projectmagnest.core.updates.application.usecase

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.projectmagnest.core.updates.domain.UpdateAdminRequiredException
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import java.util.UUID

class UpdatesOverviewUseCaseTest {
    private val admin = UUID.randomUUID()
    private val member = UUID.randomUUID()
    private val repository = InMemoryUpdatesRepository()
    private val updater = FakeUpdater()
    private val source = FakeReleaseSource()
    private val clock = MutableClock()
    private val useCase =
        UpdatesOverviewUseCase(
            repository,
            repository,
            updater,
            { it == admin },
            CheckForUpdatesUseCase(source, repository, clock, "0.1.0-alpha.2"),
            clock,
            "0.1.0-alpha.2",
        )

    @Test
    @Tag("CORE-UPD-1")
    @Tag("CORE-UPD-3")
    fun `shows the version offered with the notes between`() {
        repository.releases = listOf(release("0.1.0-alpha.1"), release("0.1.0-alpha.3"), release("0.1.0-alpha.4"))

        val result = useCase.overview(admin)

        result.currentVersion shouldBe "0.1.0-alpha.2"
        result.offer
            ?.target
            ?.version
            .toString() shouldBe "0.1.0-alpha.4"
        result.offer?.releases?.map { it.version.toString() } shouldBe listOf("0.1.0-alpha.4", "0.1.0-alpha.3")
        result.updaterInstalled shouldBe true
    }

    @Test
    @Tag("CORE-UPD-1")
    fun `later hides the banner for this admin until a newer version comes out`() {
        val otherAdmin = UUID.randomUUID()
        repository.releases = listOf(release("0.1.0-alpha.3"))
        useCase.dismiss(admin, "0.1.0-alpha.3")

        useCase.overview(admin).dismissed shouldBe true
        useCase
            .overview(admin)
            .offer
            ?.target
            ?.version
            .toString() shouldBe "0.1.0-alpha.3"

        repository.releases = listOf(release("0.1.0-alpha.3"), release("0.1.0-alpha.4"))
        useCase.overview(admin).dismissed shouldBe false
        repository.dismissals.containsKey(otherAdmin) shouldBe false
    }

    @Test
    @Tag("CORE-UPD-2")
    fun `turns the daily check off and checks now`() {
        useCase.changeCheck(admin, enabled = false).check.enabled shouldBe false
        source.releases = listOf(release("0.1.0-alpha.3"))

        useCase
            .checkNow(admin)
            .offer
            ?.target
            ?.version
            .toString() shouldBe "0.1.0-alpha.3"
    }

    @Test
    @Tag("CORE-UPD-7")
    fun `knows when the updater is not installed`() {
        updater.installed = false

        useCase.overview(admin).updaterInstalled shouldBe false
    }

    @Test
    @Tag("CORE-UPD-1")
    fun `only admins`() {
        shouldThrow<UpdateAdminRequiredException> { useCase.overview(member) }
        shouldThrow<UpdateAdminRequiredException> { useCase.checkNow(member) }
        shouldThrow<UpdateAdminRequiredException> { useCase.changeCheck(member, false) }
        shouldThrow<UpdateAdminRequiredException> { useCase.dismiss(member, "0.1.0") }
    }
}
