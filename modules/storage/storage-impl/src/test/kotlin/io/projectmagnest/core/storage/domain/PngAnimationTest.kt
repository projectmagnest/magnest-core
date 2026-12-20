package io.projectmagnest.core.storage.domain

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream

@Tag("CORE-IMG-3")
class PngAnimationTest {
    @Test
    fun `an acTL chunk before the image data means animated`() {
        PngAnimation.isAnimated(png("IHDR", "acTL", "IDAT", "IEND").inputStream()) shouldBe true
    }

    @Test
    fun `a PNG without acTL is still`() {
        PngAnimation.isAnimated(png("IHDR", "tEXt", "IDAT", "IEND").inputStream()) shouldBe false
    }

    @Test
    fun `an acTL chunk after the image data does not count`() {
        PngAnimation.isAnimated(png("IHDR", "IDAT", "acTL", "IEND").inputStream()) shouldBe false
    }

    @Test
    fun `a cut-off file is not animated`() {
        PngAnimation.isAnimated(png("IHDR").copyOf(20).inputStream()) shouldBe false
    }

    private fun png(vararg chunks: String): ByteArray {
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use { out ->
            out.write(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A))
            chunks.forEach { type ->
                val data = ByteArray(13)
                out.writeInt(data.size)
                out.write(type.toByteArray())
                out.write(data)
                out.writeInt(0)
            }
        }
        return bytes.toByteArray()
    }
}
