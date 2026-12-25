package io.projectmagnest.core.backup.application.usecase

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.projectmagnest.core.backup.api.UpdateCopyFailedException
import io.projectmagnest.core.backup.domain.CopyManifest
import io.projectmagnest.core.backup.domain.CopyRules
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

@Tag("CORE-UPD-8")
class MakeUpdateCopyUseCaseTest {
    private val database = FakeDatabase()
    private val data = FakeDataFolder()
    private val store = InMemoryCopyStore()
    private var now = Instant.parse("2026-12-25T12:00:00Z")

    private fun useCase() =
        MakeUpdateCopyUseCase(database, data, store, Clock.fixed(now, ZoneOffset.UTC), "0.1.0-alpha.2", keep = 3)

    @Test
    fun `copies the database and the keys, with the version and the newest database update`() {
        val manifest = useCase().execute()

        manifest.id.value shouldBe "20261225T120000Z_0.1.0-alpha.2"
        manifest.version shouldBe "0.1.0-alpha.2"
        manifest.databaseUpdate shouldBe "202612240900"
        manifest.files.map { it.name } shouldBe listOf(CopyManifest.DATABASE, CopyManifest.DATA_FOLDER)
        String(store.open(manifest.id, CopyManifest.DATABASE).readAllBytes()) shouldBe "database v1"
        String(store.open(manifest.id, CopyManifest.DATA_FOLDER).readAllBytes()) shouldBe "keys v1"
        store.removedUnfinished shouldBe 1
    }

    @Test
    fun `keeps the last 3 copies`() {
        repeat(5) {
            useCase().execute()
            now = now.plusSeconds(60)
        }

        store.complete() shouldHaveSize 3
        store
            .complete()
            .first()
            .id.value shouldBe "20261225T120400Z_0.1.0-alpha.2"
        store
            .complete()
            .last()
            .id.value shouldBe "20261225T120200Z_0.1.0-alpha.2"
    }

    @Test
    fun `refuses before writing anything when the disk has too little room`() {
        store.free = database.size + data.sizeBytes() + CopyRules.MARGIN_BYTES - 1

        val error = shouldThrow<UpdateCopyFailedException> { useCase().execute() }

        error.code shouldBe UpdateCopyFailedException.NOT_ENOUGH_SPACE
        error.freeBytes shouldBe store.free
        error.requiredBytes shouldBe store.free + 1
        store.complete() shouldBe emptyList()
    }

    @Test
    fun `a failed dump leaves no copy and keeps the older ones`() {
        useCase().execute()
        now = now.plusSeconds(60)
        database.failDump = true

        val error = shouldThrow<UpdateCopyFailedException> { useCase().execute() }

        error.code shouldBe UpdateCopyFailedException.FAILED
        store.complete().map { it.id.value } shouldBe listOf("20261225T120000Z_0.1.0-alpha.2")
        store.unfinished shouldBe emptySet()
    }

    @Test
    fun `a disk that fills up while writing is reported as full`() {
        database.failDump = true
        store.freeAfterWrite = 0

        shouldThrow<UpdateCopyFailedException> { useCase().execute() }.code shouldBe
            UpdateCopyFailedException.NOT_ENOUGH_SPACE
    }
}
