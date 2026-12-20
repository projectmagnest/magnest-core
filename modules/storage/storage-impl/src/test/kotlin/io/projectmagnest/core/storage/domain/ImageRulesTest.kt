package io.projectmagnest.core.storage.domain

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.projectmagnest.core.storage.api.FileVariant
import io.projectmagnest.core.storage.api.ImageFormat
import io.projectmagnest.core.storage.api.ImageRejectedException
import io.projectmagnest.core.storage.api.ImageRejection
import io.projectmagnest.core.storage.api.SaveMode
import io.projectmagnest.core.storage.api.StoredFileId
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import java.util.UUID

class ImageRulesTest {
    @Test
    @Tag("CORE-IMG-4")
    fun `refuses more pixels than the limit, counted on one frame`() {
        val limits = ImageLimits(maxFileSize = 35_000_000, maxPixels = 100_000_000)
        limits.checkPixels(10_000, 10_000)
        shouldThrow<ImageRejectedException> { limits.checkPixels(10_001, 10_000) }.reason shouldBe
            ImageRejection.TOO_MANY_PIXELS
        // No overflow with the largest sizes a header can claim.
        shouldThrow<ImageRejectedException> { limits.checkPixels(Int.MAX_VALUE, Int.MAX_VALUE) }
    }

    @Test
    fun `limits must be positive`() {
        shouldThrow<IllegalArgumentException> { ImageLimits(0, 1) }
        shouldThrow<IllegalArgumentException> { ImageLimits(1, 0) }
    }

    @Test
    @Tag("CORE-IMG-3")
    fun `compresses only in compressed mode and never animated images`() {
        Compression.shouldTry(SaveMode.COMPRESSED, animated = false) shouldBe true
        Compression.shouldTry(SaveMode.COMPRESSED, animated = true) shouldBe false
        Compression.shouldTry(SaveMode.ORIGINAL, animated = false) shouldBe false
    }

    @Test
    @Tag("CORE-IMG-3")
    fun `keeps the compressed file only when it is smaller`() {
        Compression.keepCompressed(compressedSize = 99, originalSize = 100) shouldBe true
        Compression.keepCompressed(compressedSize = 100, originalSize = 100) shouldBe false
        Compression.keepCompressed(compressedSize = 101, originalSize = 100) shouldBe false
    }

    @ParameterizedTest
    @CsvSource("1,60,40,60,40", "3,60,40,60,40", "5,60,40,40,60", "6,60,40,40,60", "8,60,40,40,60")
    @Tag("CORE-IMG-8")
    fun `turned photos are shown with width and height swapped`(
        orientation: Int,
        width: Int,
        height: Int,
        shownWidth: Int,
        shownHeight: Int,
    ) {
        val header = ImageHeader(width, height, orientation)
        header.shownWidth shouldBe shownWidth
        header.shownHeight shouldBe shownHeight
    }

    @Test
    @Tag("CORE-IMG-9")
    fun `animated GIF and WebP get an animated preview, other animations only still ones`() {
        Previews.variantsFor(ImageFormat.GIF, animated = true) shouldBe
            listOf(FileVariant.SMALL, FileVariant.MEDIUM, FileVariant.ANIMATED)
        Previews.variantsFor(ImageFormat.WEBP, animated = true) shouldBe
            listOf(FileVariant.SMALL, FileVariant.MEDIUM, FileVariant.ANIMATED)
        Previews.variantsFor(ImageFormat.PNG, animated = true) shouldBe listOf(FileVariant.SMALL, FileVariant.MEDIUM)
        Previews.variantsFor(ImageFormat.AVIF, animated = true) shouldBe listOf(FileVariant.SMALL, FileVariant.MEDIUM)
        Previews.variantsFor(ImageFormat.GIF, animated = false) shouldBe listOf(FileVariant.SMALL, FileVariant.MEDIUM)
    }

    @Test
    @Tag("CORE-IMG-8")
    fun `previews are 400 and 1200 pixels wide`() {
        Previews.widthOf(FileVariant.SMALL) shouldBe 400
        Previews.widthOf(FileVariant.ANIMATED) shouldBe 400
        Previews.widthOf(FileVariant.MEDIUM) shouldBe 1200
        shouldThrow<IllegalStateException> { Previews.widthOf(FileVariant.STORED) }
    }

    @Test
    fun `files are named by id and spread over two levels of folders`() {
        val id = StoredFileId(UUID.fromString("3fa2b8c1-0000-4000-8000-000000000001"))
        StorageKeys.of(id, FileVariant.STORED) shouldBe "files/3f/a2/3fa2b8c1-0000-4000-8000-000000000001"
        StorageKeys.of(id, FileVariant.SMALL) shouldBe "previews/3f/a2/3fa2b8c1-0000-4000-8000-000000000001-s.webp"
        StorageKeys.of(id, FileVariant.MEDIUM) shouldBe "previews/3f/a2/3fa2b8c1-0000-4000-8000-000000000001-m.webp"
        StorageKeys.of(id, FileVariant.ANIMATED) shouldBe "previews/3f/a2/3fa2b8c1-0000-4000-8000-000000000001-a.webp"
    }
}
