package io.projectmagnest.core.storage.domain

import io.kotest.matchers.longs.shouldBeInRange
import io.kotest.matchers.shouldBe
import io.projectmagnest.core.storage.api.CompressionSettings
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource

@Tag("CORE-IMG-14")
class CompressionRulesTest {
    private val default = CompressionSettings(1024, 95)

    @ParameterizedTest(name = "{0} × {1} at {2} px → {3} × {4}")
    @CsvSource(
        // the longest side
        "3000, 2000, 1024, 1024, 683",
        "2000, 3000, 1080, 720, 1080",
        "5184, 3456, 1280, 1280, 853",
        // smaller images are not enlarged
        "800, 600, 1024, 800, 600",
        "1024, 1024, 1024, 1024, 1024",
        // exactly 3 times is not "very tall" yet
        "1200, 3600, 1024, 341, 1024",
        // very tall or wide: the short side
        "1042, 9460, 1024, 1024, 9297",
        "8000, 1500, 1080, 5760, 1080",
        "1200, 3601, 1024, 1024, 3073",
        // a narrow screenshot smaller than the setting stays as it is
        "600, 5000, 1024, 600, 5000",
        // WebP allows no side above 16383 px
        "1080, 30000, 1024, 590, 16383",
        "40000, 2000, 1280, 16383, 819",
    )
    fun `target size`(
        width: Int,
        height: Int,
        side: Int,
        expectedWidth: Int,
        expectedHeight: Int,
    ) {
        Compression.targetSize(width, height, CompressionSettings(side, 95)) shouldBe (expectedWidth to expectedHeight)
    }

    @Test
    fun `a tiny image keeps at least one pixel per side`() {
        Compression.targetSize(1, 20_000, default) shouldBe (1 to 16_383)
    }

    @Test
    @Tag("CORE-COMP-3")
    fun `the estimate grows with quality and size and fits a typical photo`() {
        val photo = Compression.estimateSize(4000, 3000, default)
        photo shouldBeInRange 200_000L..400_000L
        Compression.estimateSize(4000, 3000, CompressionSettings(1024, 90)) shouldBe 228_065L
        (Compression.estimateSize(4000, 3000, CompressionSettings(1024, 100)) > photo) shouldBe true
        (Compression.estimateSize(4000, 3000, CompressionSettings(1280, 95)) > photo) shouldBe true
    }
}
