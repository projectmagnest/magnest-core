package io.projectmagnest.core.setup.application.usecase

import io.kotest.matchers.shouldBe
import io.projectmagnest.core.setup.application.port.InstallationRepository
import io.projectmagnest.core.setup.domain.Installation
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID

@Tag("CORE-START-1")
class RecordFirstStartUseCaseTest {
    private val now = Instant.parse("2026-12-19T10:00:00Z")
    private val clock = Clock.fixed(now, ZoneOffset.UTC)
    private val repository = InMemoryInstallationRepository()
    private val id = UUID.fromString("00000000-0000-0000-0000-000000000001")

    @Test
    fun `records the installation on the first start`() {
        // when
        val installation = RecordFirstStartUseCase(repository, clock) { id }.execute()

        // then
        installation shouldBe Installation(id, now)
        repository.find() shouldBe installation
    }

    @Test
    fun `keeps the first record on later starts`() {
        // given
        val first = Installation(id, now.minusSeconds(3600))
        repository.saveIfAbsent(first)

        // when
        val installation = RecordFirstStartUseCase(repository, clock) { UUID.randomUUID() }.execute()

        // then
        installation shouldBe first
    }

    /** Fake port: preferred over mocks for repositories (see be-testing skill). */
    private class InMemoryInstallationRepository : InstallationRepository {
        private var stored: Installation? = null

        override fun find(): Installation? = stored

        override fun saveIfAbsent(installation: Installation): Installation =
            stored ?: installation.also { stored = it }
    }
}
