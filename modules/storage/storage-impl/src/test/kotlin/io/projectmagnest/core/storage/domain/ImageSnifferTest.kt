package io.projectmagnest.core.storage.domain

import io.kotest.matchers.shouldBe
import io.projectmagnest.core.storage.api.ImageFormat
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import java.nio.ByteBuffer

@Tag("CORE-IMG-4")
@Tag("CORE-IMG-5")
class ImageSnifferTest {
    @Test
    fun `recognizes the supported formats by their content`() {
        ImageSniffer.sniff(bytes(0xFF, 0xD8, 0xFF, 0xE0)) shouldBe SniffedFormat.Supported(ImageFormat.JPEG)
        ImageSniffer.sniff(bytes(0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0)) shouldBe
            SniffedFormat.Supported(ImageFormat.PNG)
        ImageSniffer.sniff("GIF89a....".toByteArray()) shouldBe SniffedFormat.Supported(ImageFormat.GIF)
        ImageSniffer.sniff("GIF87a....".toByteArray()) shouldBe SniffedFormat.Supported(ImageFormat.GIF)
        ImageSniffer.sniff("RIFF\u0000\u0000\u0000\u0000WEBPVP8 ".toByteArray()) shouldBe
            SniffedFormat.Supported(ImageFormat.WEBP)
        ImageSniffer.sniff(ftyp("avif", "mif1", "miaf")) shouldBe SniffedFormat.Supported(ImageFormat.AVIF)
    }

    @Test
    fun `marks AVIF image sequences as animated`() {
        ImageSniffer.sniff(ftyp("avis", "avif", "msf1")) shouldBe SniffedFormat.Supported(ImageFormat.AVIF, true)
    }

    @Test
    fun `finds AVIF also when it is only a compatible brand`() {
        ImageSniffer.sniff(ftyp("mif1", "avif")) shouldBe SniffedFormat.Supported(ImageFormat.AVIF)
    }

    @Test
    fun `recognizes HEIC and HEIF to refuse them with their own reason`() {
        ImageSniffer.sniff(ftyp("heic", "mif1", "heic")) shouldBe SniffedFormat.Heic
        ImageSniffer.sniff(ftyp("mif1", "heic")) shouldBe SniffedFormat.Heic
        ImageSniffer.sniff(ftyp("heix")) shouldBe SniffedFormat.Heic
    }

    @Test
    fun `never takes SVG, text or other media for an image`() {
        ImageSniffer.sniff("<?xml version=\"1.0\"?><svg>".toByteArray()) shouldBe SniffedFormat.Unsupported
        ImageSniffer.sniff("<svg xmlns=\"http://www.w3.org/2000/svg\">".toByteArray()) shouldBe
            SniffedFormat.Unsupported
        ImageSniffer.sniff("Just some text".toByteArray()) shouldBe SniffedFormat.Unsupported
        ImageSniffer.sniff(ftyp("isom", "mp41")) shouldBe SniffedFormat.Unsupported
        ImageSniffer.sniff("RIFF\u0000\u0000\u0000\u0000WAVEfmt ".toByteArray()) shouldBe SniffedFormat.Unsupported
        ImageSniffer.sniff(ByteArray(0)) shouldBe SniffedFormat.Unsupported
        ImageSniffer.sniff(bytes(0, 0, 0, 8) + "ftyp".toByteArray()) shouldBe SniffedFormat.Unsupported
    }

    private fun ftyp(
        major: String,
        vararg compatible: String,
    ): ByteArray {
        val size = 16 + compatible.size * 4
        return ByteBuffer
            .allocate(size + 8)
            .putInt(size)
            .put("ftyp".toByteArray())
            .put(major.toByteArray())
            .putInt(0)
            .apply { compatible.forEach { put(it.toByteArray()) } }
            .array()
    }

    private fun bytes(vararg values: Int) = ByteArray(values.size) { values[it].toByte() }
}
