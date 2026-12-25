package io.projectmagnest.core.backup.application.usecase

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.projectmagnest.core.backup.domain.CopyId
import io.projectmagnest.core.backup.domain.RestoreRefusedException
import io.projectmagnest.core.backup.domain.RestoreRefusedException.Reason
import io.projectmagnest.core.backup.domain.RestoreRequest
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

@Tag("CORE-UPD-6")
@Tag("CORE-UPD-8")
class RestoreRequestedCopyUseCaseTest {
    private val database = FakeDatabase()
    private val data = FakeDataFolder()
    private val store = InMemoryCopyStore()
    private val copy =
        MakeUpdateCopyUseCase(
            database,
            data,
            store,
            Clock.fixed(Instant.parse("2026-12-25T12:00:00Z"), ZoneOffset.UTC),
            "0.1.0-alpha.2",
            keep = 3,
        ).execute()

    private fun restore(version: String = "0.1.0-alpha.2") =
        RestoreRequestedCopyUseCase(database, data, store, version).execute()

    @Test
    fun `does nothing without a request`() {
        restore() shouldBe null
        database.content shouldBe "database v1"
    }

    @Test
    fun `puts back the database and the keys, also when the new version had changed them, then removes the request`() {
        database.content = "database changed by 0.1.0-alpha.3"
        data.content = "keys changed by 0.1.0-alpha.3"
        store.request = RestoreRequest(copy.id, "0.1.0-alpha.2")

        restore()?.id shouldBe copy.id

        database.content shouldBe "database v1"
        data.content shouldBe "keys v1"
        store.request shouldBe null
        store.complete().map { it.id } shouldBe listOf(copy.id)
    }

    @Test
    fun `a failed restore keeps the request, so the next start tries again`() {
        store.request = RestoreRequest(copy.id, "0.1.0-alpha.2")
        database.failRestore = true

        shouldThrow<RestoreRefusedException> { restore() }.reason shouldBe Reason.RESTORE_FAILED

        store.request shouldNotBe null
        database.failRestore = false
        restore()?.id shouldBe copy.id
    }

    @Test
    fun `only the version that made the copy puts it back`() {
        store.request = RestoreRequest(copy.id, "0.1.0-alpha.2")

        shouldThrow<RestoreRefusedException> { restore("0.1.0-alpha.3") }.reason shouldBe Reason.OTHER_VERSION
        store.request shouldNotBe null
    }

    @Test
    fun `refuses a missing or damaged copy`() {
        store.request = RestoreRequest(CopyId("20261224T120000Z_0.1.0-alpha.2"), "0.1.0-alpha.2")
        shouldThrow<RestoreRefusedException> { restore() }.reason shouldBe Reason.COPY_MISSING

        store.request = RestoreRequest(copy.id, "0.1.0-alpha.2")
        store.damaged = true
        shouldThrow<RestoreRefusedException> { restore() }.reason shouldBe Reason.COPY_DAMAGED
        database.content shouldBe "database v1"
    }
}
