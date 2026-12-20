package io.projectmagnest.core.storage.domain

import io.projectmagnest.core.storage.api.ImageFormat
import java.nio.ByteBuffer

/**
 * Recognizes image formats by their signature (magic bytes), never by the file name (CORE-IMG-4). SVG, which can
 * contain scripts, is never recognized as an image (CORE-IMG-5).
 */
object ImageSniffer {
    /** How many bytes from the start of a file [sniff] needs. */
    const val HEADER_SIZE = 64

    private val JPEG = bytes(0xFF, 0xD8, 0xFF)
    private val PNG = bytes(0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
    private val GIF87 = "GIF87a".toByteArray(Charsets.US_ASCII)
    private val GIF89 = "GIF89a".toByteArray(Charsets.US_ASCII)
    private val RIFF = "RIFF".toByteArray(Charsets.US_ASCII)
    private val WEBP = "WEBP".toByteArray(Charsets.US_ASCII)
    private val FTYP = "ftyp".toByteArray(Charsets.US_ASCII)

    private val AVIF_BRANDS = setOf("avif", "avis")
    private val HEIF_BRANDS =
        setOf("heic", "heix", "heim", "heis", "hevc", "hevx", "hevm", "hevs", "mif1", "msf1", "mif2")

    private const val WEBP_TAG_OFFSET = 8
    private const val FTYP_OFFSET = 4
    private const val BRAND_OFFSET = 8
    private const val COMPATIBLE_BRANDS_OFFSET = 16
    private const val BRAND_LENGTH = 4

    fun sniff(header: ByteArray): SniffedFormat =
        when {
            header.startsWith(JPEG) -> {
                SniffedFormat.Supported(ImageFormat.JPEG)
            }

            header.startsWith(PNG) -> {
                SniffedFormat.Supported(ImageFormat.PNG)
            }

            header.startsWith(GIF87) || header.startsWith(GIF89) -> {
                SniffedFormat.Supported(ImageFormat.GIF)
            }

            header.startsWith(RIFF) && header.startsWith(WEBP, WEBP_TAG_OFFSET) -> {
                SniffedFormat.Supported(ImageFormat.WEBP)
            }

            header.startsWith(FTYP, FTYP_OFFSET) -> {
                sniffIsoMedia(header)
            }

            else -> {
                SniffedFormat.Unsupported
            }
        }

    /** AVIF and HEIC share the ISO media file format: the brands in the `ftyp` box tell them apart. */
    private fun sniffIsoMedia(header: ByteArray): SniffedFormat {
        val boxSize = readInt(header, 0).coerceAtMost(header.size)
        val major = brandAt(header, BRAND_OFFSET) ?: return SniffedFormat.Unsupported
        val compatible =
            (COMPATIBLE_BRANDS_OFFSET until boxSize step BRAND_LENGTH).mapNotNull { brandAt(header, it) }
        val brands = listOf(major) + compatible
        return when {
            brands.any { it in AVIF_BRANDS } -> {
                SniffedFormat.Supported(
                    ImageFormat.AVIF,
                    animatedSequence =
                        "avis" in brands,
                )
            }

            brands.any { it in HEIF_BRANDS } -> {
                SniffedFormat.Heic
            }

            else -> {
                SniffedFormat.Unsupported
            }
        }
    }

    private fun brandAt(
        header: ByteArray,
        offset: Int,
    ): String? =
        if (offset + BRAND_LENGTH <= header.size) {
            String(header, offset, BRAND_LENGTH, Charsets.US_ASCII)
        } else {
            null
        }

    /** A big-endian 32-bit integer at [offset], or 0 past the end. */
    private fun readInt(
        bytes: ByteArray,
        offset: Int,
    ): Int =
        if (offset + Int.SIZE_BYTES <= bytes.size) {
            ByteBuffer.wrap(bytes, offset, Int.SIZE_BYTES).int
        } else {
            0
        }

    private fun ByteArray.startsWith(
        prefix: ByteArray,
        offset: Int = 0,
    ): Boolean = size >= offset + prefix.size && prefix.indices.all { this[offset + it] == prefix[it] }

    private fun bytes(vararg values: Int) = ByteArray(values.size) { values[it].toByte() }
}
