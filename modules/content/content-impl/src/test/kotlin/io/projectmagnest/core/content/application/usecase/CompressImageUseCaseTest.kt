package io.projectmagnest.core.content.application.usecase

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.mockk.verifyOrder
import io.projectmagnest.core.content.application.port.CompressionRepository
import io.projectmagnest.core.content.application.port.CompressionRunRepository
import io.projectmagnest.core.content.application.port.ItemRepository
import io.projectmagnest.core.content.domain.CompressionNotSmallerException
import io.projectmagnest.core.content.domain.ImageFile
import io.projectmagnest.core.content.domain.ImageItem
import io.projectmagnest.core.content.domain.ImageKind
import io.projectmagnest.core.content.domain.RunItemState
import io.projectmagnest.core.content.domain.SaveSettings
import io.projectmagnest.core.storage.api.CompressionDetails
import io.projectmagnest.core.storage.api.CompressionOutcome
import io.projectmagnest.core.storage.api.CompressionSettings
import io.projectmagnest.core.storage.api.ImageFormat
import io.projectmagnest.core.storage.api.ImageRejectedException
import io.projectmagnest.core.storage.api.ImageRejection
import io.projectmagnest.core.storage.api.StoredFileId
import io.projectmagnest.core.storage.api.StoredFiles
import io.projectmagnest.core.storage.api.StoredImage
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID

@Tag("CORE-COMP-3")
class CompressImageUseCaseTest {
    private val owner = UUID.randomUUID()
    private val oldFile = UUID.randomUUID()
    private val newFile = StoredFileId(UUID.randomUUID())
    private val original = ImageFile(oldFile, ImageKind.JPEG, 4000, 3000, 3_000_000, false, false)
    private val image = ImageItem(UUID.randomUUID(), owner, null, null, null, null, original, Instant.EPOCH)
    private val items = mockk<ItemRepository>()
    private val compression = mockk<CompressionRepository>(relaxed = true)
    private val files = mockk<StoredFiles>()
    private val settings = SaveSettings(true, 1080, 90, false)
    private val useCase = CompressImageUseCase(items, compression, files) { settings }
    private val compressed =
        StoredImage(
            newFile,
            "new",
            "old",
            300_000,
            ImageFormat.WEBP,
            1080,
            810,
            false,
            false,
            CompressionDetails(1080, 90, 4000, 3000, 3_000_000),
        )

    init {
        every { items.findImage(owner, image.id) } returns image
        every { files.compress(StoredFileId(oldFile), CompressionSettings(1080, 90)) } returns
            CompressionOutcome.Compressed(compressed)
        every { compression.replaceFile(owner, image.id, oldFile, any()) } returns true
        every { files.releaseReplaced(StoredFileId(oldFile)) } returns 3_000_000
    }

    @Test
    fun `the new file is stored before the image points to it, and the original is released only after that`() {
        val result = useCase.execute(owner, image.id)

        result.freedBytes shouldBe 2_700_000
        result.image.file.compression
            ?.maxSide shouldBe 1080
        verifyOrder {
            files.compress(StoredFileId(oldFile), CompressionSettings(1080, 90))
            compression.replaceFile(owner, image.id, oldFile, any())
            files.releaseReplaced(StoredFileId(oldFile))
        }
    }

    @Test
    fun `an image that changed meanwhile keeps its original, which is never released`() {
        every { compression.replaceFile(owner, image.id, oldFile, any()) } returns false

        useCase.attempt(owner, image.id) shouldBe CompressionAttemptResult.NotFound

        verify(exactly = 0) { files.releaseReplaced(any()) }
    }

    @Test
    fun `a file that cannot be read leaves everything as it was`() {
        every { files.compress(any(), any()) } throws ImageRejectedException(ImageRejection.UNREADABLE)

        shouldThrow<ImageRejectedException> { useCase.execute(owner, image.id) }

        verify(exactly = 0) { compression.replaceFile(any(), any(), any(), any()) }
        verify(exactly = 0) { files.releaseReplaced(any()) }
    }

    @Test
    fun `a file that would not get smaller is kept, and the suggestion is hidden`() {
        every { files.compress(any(), any()) } returns CompressionOutcome.NotSmaller

        shouldThrow<CompressionNotSmallerException> { useCase.execute(owner, image.id) }

        verify { compression.keepOriginal(owner, image.id) }
        verify(exactly = 0) { compression.replaceFile(any(), any(), any(), any()) }
    }

    @Test
    fun `nothing is freed while the original is still used elsewhere`() {
        every { files.releaseReplaced(StoredFileId(oldFile)) } returns 0

        useCase.execute(owner, image.id).freedBytes shouldBe 0
    }

    @Test
    @Tag("CORE-COMP-4")
    fun `a run records each image and goes on after one that fails`() {
        val runs = mockk<CompressionRunRepository>(relaxed = true)
        val run = UUID.randomUUID()
        val broken = UUID.randomUUID()
        val other = image.copy(id = UUID.randomUUID())
        every { items.findImage(owner, other.id) } returns other
        every { items.findImage(owner, broken) } returns image.copy(id = broken, file = original.copy(fileId = broken))
        every { files.compress(StoredFileId(broken), any()) } throws ImageRejectedException(ImageRejection.UNREADABLE)
        every { compression.replaceFile(owner, other.id, oldFile, any()) } returns true
        every { runs.ownerOfRunning(run) } returns owner
        every { runs.nextPending(run) } returnsMany listOf(broken, other.id, null)

        RunCompressionUseCase(runs, useCase, Clock.fixed(Instant.EPOCH, ZoneOffset.UTC)).execute(run)

        verifyOrder {
            runs.record(run, broken, RunItemState.FAILED, 0)
            runs.record(run, other.id, RunItemState.COMPRESSED, 2_700_000)
            runs.finishIfDone(run, Instant.EPOCH)
        }
    }
}
