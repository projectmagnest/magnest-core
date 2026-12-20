package io.projectmagnest.core.storage.application.port

import io.projectmagnest.core.storage.api.ConversionFormat
import io.projectmagnest.core.storage.api.FileVariant
import io.projectmagnest.core.storage.api.ImageFormat
import io.projectmagnest.core.storage.domain.ImageHeader
import io.projectmagnest.core.storage.domain.UnreadableImageException
import java.io.OutputStream
import java.nio.file.Path

/**
 * Image work done by a native library. Every method may throw [UnreadableImageException] when the file cannot be
 * read. Callers run it on the bounded [ProcessingSlots], never on request threads directly.
 */
interface ImageProcessor {
    /** Reads only the header: size, orientation and frames. Nothing is unpacked. */
    fun inspect(
        file: Path,
        format: ImageFormat,
    ): ImageHeader

    /**
     * Writes [source] as high-quality WebP to [target]: turned the right way up, longest side at most `maxSide`
     * (never enlarged), metadata kept. Returns the size of the result in pixels (width, height).
     */
    fun compress(
        source: Path,
        target: Path,
        maxSide: Int,
        quality: Int,
    ): Pair<Int, Int>

    /**
     * Writes one WebP preview of [source] to [target], [width] pixels wide (never enlarged), turned the right way
     * up.
     */
    fun preview(
        source: Path,
        variant: FileVariant,
        width: Int,
        target: Path,
    )

    /** Writes the first frame of [source] converted to [format] to [output], metadata kept. */
    fun convert(
        source: Path,
        format: ConversionFormat,
        output: OutputStream,
    )
}
