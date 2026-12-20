package io.projectmagnest.core.storage.domain

import java.io.DataInputStream
import java.io.EOFException
import java.io.InputStream

/**
 * Finds out whether a PNG is animated (APNG). libvips reads only the first frame of an APNG, so it would not notice:
 * an `acTL` chunk before the first `IDAT` chunk marks the animation. Reads only chunk headers.
 */
object PngAnimation {
    private const val SIGNATURE_LENGTH = 8L
    private const val CRC_LENGTH = 4L

    fun isAnimated(png: InputStream): Boolean {
        val input = DataInputStream(png)
        return try {
            input.skipNBytes(SIGNATURE_LENGTH)
            generateSequence { readChunkHeader(input) }
                .map { (type, length) ->
                    if (type != "acTL") input.skipNBytes(length + CRC_LENGTH)
                    type
                }.takeWhile { it != "IDAT" && it != "IEND" }
                .any { it == "acTL" }
        } catch (_: EOFException) {
            false
        }
    }

    private fun readChunkHeader(input: DataInputStream): Pair<String, Long> {
        val length = input.readInt().toLong() and 0xFFFFFFFFL
        val type = String(input.readNBytes(4), Charsets.US_ASCII)
        return type to length
    }
}
