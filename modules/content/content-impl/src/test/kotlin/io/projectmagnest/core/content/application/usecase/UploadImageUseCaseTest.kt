package io.projectmagnest.core.content.application.usecase

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import io.projectmagnest.core.content.application.port.CollectionRepository
import io.projectmagnest.core.content.application.port.ItemRepository
import io.projectmagnest.core.content.domain.Duplicate
import io.projectmagnest.core.content.domain.IdempotencyKeyInvalidException
import io.projectmagnest.core.content.domain.ImageFile
import io.projectmagnest.core.content.domain.ImageKind
import io.projectmagnest.core.content.domain.NewImage
import io.projectmagnest.core.content.domain.SaveSettings
import io.projectmagnest.core.content.domain.SourceUrlInvalidException
import io.projectmagnest.core.content.domain.UploadInProgressException
import io.projectmagnest.core.storage.api.CompressionSettings
import io.projectmagnest.core.storage.api.ImageFormat
import io.projectmagnest.core.storage.api.ImageUploads
import io.projectmagnest.core.storage.api.ReceivedImage
import io.projectmagnest.core.storage.api.SaveMode
import io.projectmagnest.core.storage.api.StoredFileId
import io.projectmagnest.core.storage.api.StoredFiles
import io.projectmagnest.core.storage.api.StoredImage
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID

/** What the browser extension sends with an image (EXT-IMG-1, 5) and repeated requests (EXT-QUEUE-3). */
class UploadImageUseCaseTest {
    private val now = Instant.parse("2026-12-01T10:00:00Z")
    private val owner = UUID.randomUUID()
    private val key = UUID.randomUUID()
    private val items = mockk<ItemRepository>()
    private val collections = mockk<CollectionRepository>(relaxed = true)
    private val uploads = mockk<ImageUploads>(relaxed = true)
    private val files = mockk<StoredFiles>(relaxed = true)
    private val requests = InMemoryUploadRequests()
    private val received = ReceivedImage(UUID.randomUUID(), "ab", 5, ImageFormat.PNG, 10, 20, false)
    private val saved = mutableListOf<NewImage>()
    private val waits = mutableListOf<Duration>()
    private var settings = SaveSettings.DEFAULT
    private val useCase =
        UploadImageUseCase(
            uploads,
            files,
            items,
            collections,
            mockk(relaxed = true),
            requests,
            { settings },
            Clock.fixed(now, ZoneOffset.UTC),
            sleep = { waits += it },
        )

    init {
        every { uploads.receive(any()) } returns received
        every { uploads.store(received, any(), any()) } returns
            StoredImage(StoredFileId(UUID.randomUUID()), "ab", "ab", 5, ImageFormat.PNG, 10, 20, false, false)
        every { files.findByFingerprint(any()) } returns emptySet()
        val image = slot<NewImage>()
        every { items.insertImage(capture(image), any()) } answers {
            saved += image.captured
            requests.complete(image.captured)
            true
        }
    }

    private fun upload(
        key: String? = this.key.toString(),
        sourceUrl: String? = null,
        screenshot: Boolean = false,
        saveDuplicates: Boolean = false,
    ) = useCase.execute(
        UploadImageCommand(
            owner,
            "x".byteInputStream(),
            SaveMode.ORIGINAL,
            null,
            saveDuplicates,
            null,
            sourceUrl,
            screenshot,
            key,
        ),
    )

    @Test
    @Tag("EXT-IMG-1")
    @Tag("EXT-IMG-5")
    fun `the page address and the screenshot flag are kept with the image`() {
        val result = upload(sourceUrl = "https://example.org/a?b=c#d", screenshot = true)

        saved.single().sourceUrl shouldBe "https://example.org/a?b=c#d"
        saved.single().screenshot shouldBe true
        result.shouldBeInstanceOf<UploadImageResult.Saved>().image.screenshot shouldBe true
    }

    @ParameterizedTest
    @ValueSource(strings = ["javascript:alert(1)", "file:///etc/passwd", "/relative", "https://", "data:image/png,x"])
    @Tag("EXT-IMG-1")
    fun `only absolute http and https page addresses are taken`(address: String) {
        shouldThrow<SourceUrlInvalidException> { upload(sourceUrl = address) }
        shouldThrow<SourceUrlInvalidException> { upload(sourceUrl = "https://example.org/" + "a".repeat(2048)) }
        saved.shouldBeEmpty()
        requests.rows.size shouldBe 0
    }

    @Test
    @Tag("EXT-QUEUE-3")
    fun `a repeat gets the first answer again and saves nothing`() {
        // given
        val first = upload().shouldBeInstanceOf<UploadImageResult.Saved>()

        // when
        val again = upload().shouldBeInstanceOf<UploadImageResult.Saved>()

        // then
        saved.size shouldBe 1
        again.replayed shouldBe true
        again.image.id shouldBe first.image.id
        verify(exactly = 1) { uploads.receive(any()) }
    }

    @Test
    @Tag("EXT-QUEUE-3")
    fun `a key that is not a UUID is refused before anything is read`() {
        shouldThrow<IdempotencyKeyInvalidException> { upload(key = "abc") }
        verify(exactly = 0) { uploads.receive(any()) }
    }

    @Test
    @Tag("EXT-QUEUE-3")
    fun `without a key every request saves, as before`() {
        upload(key = null)
        upload(key = null)
        saved.size shouldBe 2
    }

    @Test
    @Tag("EXT-QUEUE-3")
    fun `a repeat while the first is still saving waits for its answer`() {
        // given
        requests.rows[owner to key] = InMemoryUploadRequests.Row(now)
        var claims = 0
        requests.beforeClaim = {
            if (++claims == 3) {
                requests.complete(
                    NewImage(UUID.randomUUID(), owner, fileOf(), null, now, idempotencyKey = key),
                )
            }
        }

        // when
        val result = upload().shouldBeInstanceOf<UploadImageResult.Saved>()

        // then
        result.replayed shouldBe true
        waits shouldBe listOf(UploadImageUseCase.POLL, UploadImageUseCase.POLL)
        saved.shouldBeEmpty()
    }

    @Test
    @Tag("EXT-QUEUE-3")
    fun `a repeat gives up after 30 seconds and asks the client to come back`() {
        requests.rows[owner to key] = InMemoryUploadRequests.Row(now)

        val error = shouldThrow<UploadInProgressException> { upload() }

        error.retryAfter shouldBe UploadImageUseCase.RETRY_AFTER
        waits.fold(Duration.ZERO, Duration::plus) shouldBe UploadImageUseCase.MAX_WAIT
        saved.shouldBeEmpty()
    }

    @Test
    @Tag("EXT-QUEUE-3")
    fun `a key left pending by a request that died is taken over`() {
        requests.rows[owner to key] = InMemoryUploadRequests.Row(now.minus(Duration.ofMinutes(11)))

        upload().shouldBeInstanceOf<UploadImageResult.Saved>().replayed shouldBe false
        saved.size shouldBe 1
    }

    @Test
    @Tag("EXT-QUEUE-3")
    @Tag("CORE-IMG-7")
    fun `a duplicate held back keeps no key, so Save anyway can send it again`() {
        // given
        every { files.findByFingerprint("ab") } returns setOf(StoredFileId(UUID.randomUUID()))
        every { items.findDuplicate(owner, any()) } returns Duplicate(UUID.randomUUID(), now)

        // when
        upload().shouldBeInstanceOf<UploadImageResult.HeldBack>()

        // then
        requests.rows.size shouldBe 0
        upload(saveDuplicates = true).shouldBeInstanceOf<UploadImageResult.Saved>().replayed shouldBe false
    }

    @Test
    @Tag("EXT-QUEUE-3")
    fun `an error gives the key up`() {
        every { uploads.store(received, any(), any()) } throws IllegalStateException("disk full")

        shouldThrow<IllegalStateException> { upload() }

        requests.rows.size shouldBe 0
    }

    private fun fileOf() = ImageFile(UUID.randomUUID(), ImageKind.PNG, 1, 1, 1, false, false)

    @Test
    @Tag("CORE-IMG-14")
    fun `the owner's size and quality are read when the image arrives`() {
        settings = SaveSettings(lastChoiceCompressed = true, maxSide = 1280, quality = 90, alwaysCompress = false)

        upload()

        verify { uploads.store(received, SaveMode.ORIGINAL, CompressionSettings(1280, 90)) }
    }

    @Test
    @Tag("CORE-IMG-16")
    fun `while originals are turned off an image sent as the original is compressed, never refused`() {
        settings = SaveSettings(lastChoiceCompressed = false, maxSide = 1024, quality = 95, alwaysCompress = true)

        upload().shouldBeInstanceOf<UploadImageResult.Saved>()

        verify { uploads.store(received, SaveMode.COMPRESSED, CompressionSettings(1024, 95)) }
    }
}
