package io.projectmagnest.core.storage.application.usecase

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.projectmagnest.core.storage.adapter.outbound.file.FileMediaStore
import io.projectmagnest.core.storage.adapter.outbound.file.FileUploadArea
import io.projectmagnest.core.storage.adapter.outbound.file.MediaFolder
import io.projectmagnest.core.storage.api.ConversionFormat
import io.projectmagnest.core.storage.api.FileUsage
import io.projectmagnest.core.storage.api.FileVariant
import io.projectmagnest.core.storage.api.SaveMode
import io.projectmagnest.core.storage.api.StoredFileId
import io.projectmagnest.core.storage.domain.ImageLimits
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.FileTime
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID

class StoredFilesAndCleanupTest {
    @TempDir
    lateinit var dir: Path

    // The real time: file ages come from the disk.
    private val now = Instant.now()
    private val processor = FakeImageProcessor()
    private val files = InMemoryStoredFileRepository()
    private var used = emptySet<StoredFileId>()
    private lateinit var media: FileMediaStore
    private lateinit var uploads: FileUploadArea
    private lateinit var receive: ReceiveImageUseCase
    private lateinit var storedFiles: StoredFilesUseCase

    @BeforeEach
    fun setUp() {
        val folder = MediaFolder(dir).prepare()
        media = FileMediaStore(folder)
        uploads = FileUploadArea(folder)
        receive = ReceiveImageUseCase(uploads, processor, DirectSlots, { ImageLimits(1_000, 10_000) })
        storedFiles = StoredFilesUseCase(media, files, processor, DirectSlots)
    }

    @Test
    @Tag("CORE-IMG-7")
    fun `finds files by the fingerprint of the stored bytes and of the upload before compression`() {
        val stored = storeAt(now, SaveMode.COMPRESSED)

        storedFiles.findByFingerprint(stored.uploadSha256) shouldBe setOf(stored.id)
        storedFiles.findByFingerprint(stored.sha256.uppercase()) shouldBe setOf(stored.id)
        storedFiles.findByFingerprint("0".repeat(64)) shouldBe emptySet()
    }

    @Test
    @Tag("CORE-IMG-8")
    fun `opens the stored file with its type and previews as WebP`() {
        val stored = storeAt(now)

        storedFiles.open(stored.id, FileVariant.STORED).shouldNotBeNull().mimeType shouldBe "image/jpeg"
        storedFiles.open(stored.id, FileVariant.SMALL).shouldNotBeNull().mimeType shouldBe "image/webp"
        storedFiles.open(stored.id, FileVariant.ANIMATED).shouldBeNull()
        storedFiles.open(StoredFileId(UUID.randomUUID()), FileVariant.STORED).shouldBeNull()
    }

    @Test
    @Tag("CORE-ITEM-6")
    fun `converts a stored file for downloading`() {
        val stored = storeAt(now)
        val output = ByteArrayOutputStream()

        storedFiles.convert(stored.id, ConversionFormat.PNG, output)

        output.toString() shouldBe "PNG"
        shouldThrow<IllegalArgumentException> {
            storedFiles.convert(StoredFileId(UUID.randomUUID()), ConversionFormat.JPEG, output)
        }
    }

    @Test
    fun `removes unused files a day after they were last claimed, keeps used and recent ones`() {
        val unusedOld = storeAt(now.minus(Duration.ofDays(2)), bytes = jpegBytes(101))
        val usedOld = storeAt(now.minus(Duration.ofDays(2)), bytes = jpegBytes(102))
        val unusedRecent = storeAt(now.minus(Duration.ofHours(2)), bytes = jpegBytes(103))
        used = setOf(usedOld.id)

        val report = cleanup().execute()

        report.unusedFiles shouldBe 1
        files.find(unusedOld.id).shouldBeNull()
        media.open(unusedOld.id, FileVariant.STORED, "image/jpeg").shouldBeNull()
        media.open(unusedOld.id, FileVariant.SMALL, "image/webp").shouldBeNull()
        files.find(usedOld.id).shouldNotBeNull()
        files.find(unusedRecent.id).shouldNotBeNull()
    }

    @Test
    fun `removes temporary uploads after an hour and files without a row`() {
        val old = receive.execute(jpegBytes().inputStream())
        val fresh = receive.execute(jpegBytes(99).inputStream())
        age(dir.resolve("tmp").resolve(old.token.toString()), Duration.ofHours(2))
        val stored = storeAt(now, bytes = jpegBytes(104))
        files.rows.remove(stored.id)
        age(media.pathOf(stored.id), Duration.ofHours(2))

        val report = cleanup().execute()

        report.temporaryUploads shouldBe 1
        report.filesWithoutRow shouldBe 1
        uploads.upload(old.token).shouldBeNull()
        uploads.upload(fresh.token).shouldNotBeNull()
        Files.exists(media.pathOf(stored.id)) shouldBe false
    }

    @Test
    fun `nothing to clean up in an empty media folder`() {
        cleanup().execute().total shouldBe 0
    }

    private fun cleanup() =
        CleanUpStorageUseCase(
            uploads,
            media,
            files,
            FileUsage { ids ->
                ids.filter { it in used }.toSet()
            },
            Clock.fixed(now, ZoneOffset.UTC),
        )

    private fun storeAt(
        at: Instant,
        mode: SaveMode = SaveMode.ORIGINAL,
        bytes: ByteArray = jpegBytes(),
    ) = StoreImageUseCase(uploads, media, processor, DirectSlots, files, Clock.fixed(at, ZoneOffset.UTC))
        .execute(receive.execute(bytes.inputStream()), mode, SETTINGS)

    private fun age(
        path: Path,
        by: Duration,
    ) {
        Files.setLastModifiedTime(path, FileTime.from(Instant.now().minus(by)))
    }
}
