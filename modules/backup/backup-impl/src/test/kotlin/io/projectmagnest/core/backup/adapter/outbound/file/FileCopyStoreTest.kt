package io.projectmagnest.core.backup.adapter.outbound.file

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.projectmagnest.core.backup.domain.CopyId
import io.projectmagnest.core.backup.domain.CopyManifest
import io.projectmagnest.core.backup.domain.RestoreRequest
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.time.Instant
import java.util.HexFormat

@Tag("CORE-UPD-8")
class FileCopyStoreTest {
    @TempDir
    lateinit var root: Path

    private val store by lazy { FileCopyStore(root) }
    private val id = CopyId("20261225T120000Z_0.1.0-alpha.2")

    private fun makeCopy(copyId: CopyId = id): CopyManifest =
        store.begin(copyId).use { copy ->
            val database = copy.write(CopyManifest.DATABASE) { it.write("dump".toByteArray()) }
            val data = copy.write(CopyManifest.DATA_FOLDER) { it.write("zip".toByteArray()) }
            CopyManifest(
                copyId,
                "0.1.0-alpha.2",
                Instant.parse("2026-12-25T12:00:00Z"),
                "202612240900",
                listOf(database, data),
            ).also(copy::commit)
        }

    @Test
    fun `a committed copy is complete, with its files, sizes and checksums in the manifest`() {
        val manifest = makeCopy()

        store.complete() shouldBe listOf(manifest)
        store.isIntact(manifest) shouldBe true
        manifest.file(CopyManifest.DATABASE)?.sha256 shouldBe
            HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest("dump".toByteArray()))
        Files.readString(root.resolve("before-update/${id.value}/manifest.json")) shouldContain
            """"databaseUpdate":"202612240900""""
    }

    @Test
    fun `a copy that was not committed leaves nothing`() {
        shouldThrow<IOException> {
            store.begin(id).use { copy -> copy.write(CopyManifest.DATABASE) { throw IOException("disk full") } }
        }

        store.complete() shouldBe emptyList()
        Files.list(root.resolve("before-update")).use { it.count() } shouldBe 0
    }

    @Test
    fun `a copy cut short by a power loss is never listed and is removed later`() {
        Files.createDirectories(root.resolve("before-update/.unfinished-${id.value}"))
        Files.writeString(root.resolve("before-update/.unfinished-${id.value}/database.dump"), "half")

        store.complete() shouldBe emptyList()
        store.removeUnfinished()
        Files.exists(root.resolve("before-update/.unfinished-${id.value}")) shouldBe false
    }

    @Test
    fun `a changed file makes the copy damaged`() {
        val manifest = makeCopy()
        Files.writeString(root.resolve("before-update/${id.value}/database.dump"), "dumP")

        store.isIntact(manifest) shouldBe false
    }

    @Test
    fun `removes a copy`() {
        makeCopy()
        store.remove(id)

        store.complete() shouldBe emptyList()
    }

    @Test
    fun `reads and removes the updater's restore request`() {
        store.restoreRequest() shouldBe null
        Files.writeString(
            root.resolve("restore-request.json"),
            """{"copyId":"${id.value}","version":"0.1.0-alpha.2"}""",
        )

        store.restoreRequest() shouldBe RestoreRequest(id, "0.1.0-alpha.2")
        store.removeRestoreRequest()
        store.restoreRequest() shouldBe null
    }

    @Test
    fun `knows the free space of its disk`() {
        (store.freeBytes() > 0) shouldBe true
    }
}
