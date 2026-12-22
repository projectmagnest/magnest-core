package io.projectmagnest.core.storage.application.usecase

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.projectmagnest.core.storage.adapter.outbound.file.FileMediaStore
import io.projectmagnest.core.storage.adapter.outbound.file.FileUploadArea
import io.projectmagnest.core.storage.adapter.outbound.file.MediaFolder
import io.projectmagnest.core.storage.api.DiskFullException
import io.projectmagnest.core.storage.api.FileVariant
import io.projectmagnest.core.storage.api.ImageFormat
import io.projectmagnest.core.storage.api.ImageRejectedException
import io.projectmagnest.core.storage.api.ImageRejection
import io.projectmagnest.core.storage.api.SaveMode
import io.projectmagnest.core.storage.api.StoredFileId
import io.projectmagnest.core.storage.domain.ImageHeader
import io.projectmagnest.core.storage.domain.ImageLimits
import io.projectmagnest.core.storage.domain.StoredFile
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID

/** [ReceiveImageUseCase], [StoreImageUseCase] and [DiscardImageUseCase] with a real media folder and fakes. */
class SaveImageUseCasesTest {
    @TempDir
    lateinit var dir: Path

    private val clock = Clock.fixed(Instant.parse("2026-12-21T10:00:00Z"), ZoneOffset.UTC)
    private val processor = FakeImageProcessor()
    private val files = InMemoryStoredFileRepository()
    private var limits = ImageLimits(maxFileSize = 1_000, maxPixels = 10_000)
    private var diskFull = false
    private lateinit var media: FileMediaStore
    private lateinit var uploads: FileUploadArea
    private lateinit var receive: ReceiveImageUseCase
    private lateinit var store: StoreImageUseCase

    @BeforeEach
    fun setUp() {
        val folder = MediaFolder(dir).prepare()
        media = FileMediaStore(folder)
        uploads = FileUploadArea(folder)
        receive =
            ReceiveImageUseCase(
                uploads,
                processor,
                DirectSlots,
                { limits },
                { if (diskFull) throw DiskFullException() },
            )
        store =
            StoreImageUseCase(uploads, media, processor, DirectSlots, files, clock, {
                if (diskFull) throw DiskFullException()
            })
    }

    @Test
    @Tag("CORE-IMG-4")
    fun `receives a supported image with its fingerprint, size and shown dimensions`() {
        processor.header = ImageHeader(width = 60, height = 40, orientation = 6)

        val received = receive.execute(jpegBytes().inputStream())

        received.format shouldBe ImageFormat.JPEG
        received.size shouldBe 100
        received.sha256 shouldBe sha256(jpegBytes())
        received.width shouldBe 40
        received.height shouldBe 60
        received.animated shouldBe false
        uploads.upload(received.token).shouldNotBeNull()
    }

    @Test
    @Tag("CORE-IMG-4")
    fun `refuses a file above the size limit and keeps nothing`() {
        val error = shouldThrow<ImageRejectedException> { receive.execute(jpegBytes(1_001).inputStream()) }

        error.reason shouldBe ImageRejection.TOO_LARGE
        temporaryUploads() shouldBe 0
    }

    @Test
    @Tag("CORE-IMG-5")
    fun `refuses files by their content, HEIC with its own reason`() {
        shouldThrow<ImageRejectedException> { receive.execute("<svg></svg>".byteInputStream()) }.reason shouldBe
            ImageRejection.UNSUPPORTED
        val heic = byteArrayOf(0, 0, 0, 24) + "ftypheic".toByteArray() + ByteArray(4) + "mif1heic".toByteArray()
        shouldThrow<ImageRejectedException> { receive.execute(heic.inputStream()) }.reason shouldBe ImageRejection.HEIC
        temporaryUploads() shouldBe 0
    }

    @Test
    @Tag("CORE-IMG-4")
    fun `refuses too many pixels from the header`() {
        processor.header = ImageHeader(width = 101, height = 100)

        shouldThrow<ImageRejectedException> { receive.execute(jpegBytes().inputStream()) }.reason shouldBe
            ImageRejection.TOO_MANY_PIXELS
        temporaryUploads() shouldBe 0
    }

    @Test
    @Tag("CORE-IMG-5")
    fun `refuses a file that looks like an image but cannot be read`() {
        processor.unreadable = true

        shouldThrow<ImageRejectedException> { receive.execute(jpegBytes().inputStream()) }.reason shouldBe
            ImageRejection.UNREADABLE
    }

    @Test
    @Tag("CORE-IMG-12")
    fun `refuses to receive anything when the disk is full`() {
        diskFull = true

        shouldThrow<DiskFullException> { receive.execute(jpegBytes().inputStream()) }
        temporaryUploads() shouldBe 0
    }

    @Test
    @Tag("CORE-IMG-12")
    fun `an upload received before the disk filled up is not written, and its temporary file is gone`() {
        val received = receive.execute(jpegBytes().inputStream())
        diskFull = true

        shouldThrow<DiskFullException> { store.execute(received, SaveMode.ORIGINAL, SETTINGS) }
        temporaryUploads() shouldBe 0
        files.rows shouldBe emptyMap()
    }

    @Test
    @Tag("CORE-IMG-9")
    fun `an image with several frames is animated`() {
        processor.header = ImageHeader(width = 60, height = 40, frames = 3)

        receive.execute(jpegBytes().inputStream()).animated shouldBe true
    }

    @Test
    @Tag("CORE-IMG-3")
    fun `stores the original with previews and records it`() {
        val received = receive.execute(jpegBytes().inputStream())

        val stored = store.execute(received, SaveMode.ORIGINAL, SETTINGS)

        stored.sha256 shouldBe received.sha256
        stored.uploadSha256 shouldBe received.sha256
        stored.format shouldBe ImageFormat.JPEG
        stored.size shouldBe 100
        processor.compressions shouldBe 0
        processor.previews shouldContainExactly listOf(FileVariant.SMALL, FileVariant.MEDIUM)
        media
            .open(
                stored.id,
                FileVariant.STORED,
                "image/jpeg",
            ).shouldNotBeNull()
            .open()
            .use { it.readAllBytes() } shouldBe
            jpegBytes()
        files.find(stored.id).shouldNotBeNull().claimedAt shouldBe clock.instant()
        temporaryUploads() shouldBe 0
    }

    @Test
    @Tag("CORE-IMG-3")
    fun `stores the compressed version when it is smaller`() {
        val received = receive.execute(jpegBytes().inputStream())

        val stored = store.execute(received, SaveMode.COMPRESSED, SETTINGS)

        stored.format shouldBe ImageFormat.WEBP
        stored.size shouldBe 10
        stored.uploadSha256 shouldBe received.sha256
        stored.sha256 shouldNotBe received.sha256
        files.find(stored.id).shouldNotBeNull().mimeType shouldBe "image/webp"
    }

    @Test
    @Tag("CORE-IMG-3")
    fun `keeps the original when compressing would make it larger`() {
        processor.compressedBytes = 500
        val received = receive.execute(jpegBytes().inputStream())

        val stored = store.execute(received, SaveMode.COMPRESSED, SETTINGS)

        processor.compressions shouldBe 1
        stored.format shouldBe ImageFormat.JPEG
        stored.sha256 shouldBe received.sha256
    }

    @Test
    @Tag("CORE-IMG-3")
    fun `never compresses an animated image and gives it an animated preview`() {
        processor.header = ImageHeader(width = 60, height = 40, frames = 3)
        val gif = "GIF89a".toByteArray() + ByteArray(50)
        val received = receive.execute(gif.inputStream())

        val stored = store.execute(received, SaveMode.COMPRESSED, SETTINGS)

        processor.compressions shouldBe 0
        stored.format shouldBe ImageFormat.GIF
        stored.animated shouldBe true
        processor.previews shouldContainExactly listOf(FileVariant.SMALL, FileVariant.MEDIUM, FileVariant.ANIMATED)
    }

    @Test
    fun `stores the same content only once`() {
        val first = store.execute(receive.execute(jpegBytes().inputStream()), SaveMode.ORIGINAL, SETTINGS)
        processor.previews.clear()

        val second = store.execute(receive.execute(jpegBytes().inputStream()), SaveMode.ORIGINAL, SETTINGS)

        second.id shouldBe first.id
        files.rows.size shouldBe 1
        processor.previews shouldBe emptyList()
    }

    @Test
    fun `reusing a file claims it again, so that the cleanup leaves it alone`() {
        val first = store.execute(receive.execute(jpegBytes().inputStream()), SaveMode.ORIGINAL, SETTINGS)
        files.rows[first.id] = files.rows.getValue(first.id).copy(claimedAt = Instant.parse("2026-01-01T00:00:00Z"))

        store.execute(receive.execute(jpegBytes().inputStream()), SaveMode.ORIGINAL, SETTINGS)

        files.find(first.id).shouldNotBeNull().claimedAt shouldBe clock.instant()
    }

    @Test
    fun `uses the file another upload stored at the same moment and removes its own`() {
        val received = receive.execute(jpegBytes().inputStream())
        val otherId = StoredFileId(UUID.randomUUID())
        files.concurrentInsert =
            StoredFile(
                otherId,
                "files/x",
                received.sha256,
                received.sha256,
                100,
                "image/jpeg",
                clock.instant(),
                clock.instant(),
            )

        val stored = store.execute(received, SaveMode.ORIGINAL, SETTINGS)

        stored.id shouldBe otherId
        Files.walk(dir.resolve("files")).use { paths -> paths.filter(Files::isRegularFile).count() } shouldBe 0
    }

    @Test
    @Tag("CORE-IMG-5")
    fun `a file that turns out to be unreadable while storing is refused and removed`() {
        val received = receive.execute(jpegBytes().inputStream())
        processor.unreadable = true

        shouldThrow<ImageRejectedException> { store.execute(received, SaveMode.ORIGINAL, SETTINGS) }.reason shouldBe
            ImageRejection.UNREADABLE
        files.rows.size shouldBe 0
        temporaryUploads() shouldBe 0
    }

    @Test
    @Tag("CORE-IMG-5")
    fun `storing an upload that is already gone is refused`() {
        val received = receive.execute(jpegBytes().inputStream())
        DiscardImageUseCase(uploads).execute(received)

        uploads.upload(received.token).shouldBeNull()
        shouldThrow<ImageRejectedException> { store.execute(received, SaveMode.ORIGINAL, SETTINGS) }.reason shouldBe
            ImageRejection.UNREADABLE
    }

    private fun temporaryUploads(): Int =
        dir
            .resolve("tmp")
            .toFile()
            .listFiles()
            ?.size ?: 0

    private fun sha256(bytes: ByteArray) =
        java.util.HexFormat
            .of()
            .formatHex(
                java.security.MessageDigest
                    .getInstance("SHA-256")
                    .digest(bytes),
            )
}
