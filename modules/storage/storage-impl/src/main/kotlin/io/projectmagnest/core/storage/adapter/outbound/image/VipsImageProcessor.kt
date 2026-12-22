package io.projectmagnest.core.storage.adapter.outbound.image

import app.photofox.vipsffm.VImage
import app.photofox.vipsffm.VTarget
import app.photofox.vipsffm.Vips
import app.photofox.vipsffm.VipsError
import app.photofox.vipsffm.VipsOption
import io.projectmagnest.core.storage.api.ConversionFormat
import io.projectmagnest.core.storage.api.FileVariant
import io.projectmagnest.core.storage.api.ImageFormat
import io.projectmagnest.core.storage.application.port.ImageProcessor
import io.projectmagnest.core.storage.domain.ImageHeader
import io.projectmagnest.core.storage.domain.UnreadableImageException
import java.io.OutputStream
import java.lang.foreign.Arena
import java.nio.file.Path
import java.util.concurrent.atomic.AtomicReference

/**
 * [ImageProcessor] with libvips. Only files whose content was recognized as a supported format reach it, and the
 * header is read with the loader of exactly that format, so no other libvips loader (SVG, PDF, …) is ever used.
 */
class VipsImageProcessor : ImageProcessor {
    init {
        Libvips.start()
    }

    override fun inspect(
        file: Path,
        format: ImageFormat,
    ): ImageHeader =
        vips { arena ->
            val image = load(arena, file, format)
            ImageHeader(
                width = image.width,
                height = image.height,
                orientation = image.getInt(ORIENTATION) ?: 1,
                // libvips counts the top-level images of an AVIF as pages; only an `avis` brand means animation.
                frames = if (format == ImageFormat.AVIF) 1 else image.getInt(PAGES) ?: 1,
            )
        }

    override fun compress(
        source: Path,
        target: Path,
        width: Int,
        height: Int,
        quality: Int,
    ): Pair<Int, Int> =
        vips { arena ->
            // thumbnail turns the image the right way up (and resets the orientation), shrinks while loading and
            // keeps the metadata; webpsave keeps EXIF, XMP and the colour profile by default.
            val image =
                VImage.thumbnail(
                    arena,
                    source.toString(),
                    width,
                    VipsOption.Int("height", height),
                    VipsOption.Enum("size", SIZE_DOWN),
                    VipsOption.Enum("fail_on", FAIL_ON_TRUNCATED),
                )
            image.webpsave(target.toString(), VipsOption.Int("Q", quality), VipsOption.Boolean("smart_subsample", true))
            image.width to image.height
        }

    override fun preview(
        source: Path,
        variant: FileVariant,
        width: Int,
        target: Path,
    ) {
        vips { arena ->
            val input = if (variant == FileVariant.ANIMATED) "$source[n=-1]" else source.toString()
            VImage
                .thumbnail(
                    arena,
                    input,
                    width,
                    VipsOption.Int("height", UNLIMITED),
                    VipsOption.Enum("size", SIZE_DOWN),
                    VipsOption.Enum("fail_on", FAIL_ON_TRUNCATED),
                ).webpsave(
                    target.toString(),
                    VipsOption.Int("Q", PREVIEW_QUALITY),
                    // Previews keep only the colour profile: no camera details or places in what the grid loads.
                    VipsOption.Int("keep", KEEP_ICC),
                )
        }
    }

    override fun convert(
        source: Path,
        format: ConversionFormat,
        output: OutputStream,
    ) {
        vips { arena ->
            val image = VImage.newFromFile(arena, source.toString())
            val target = VTarget.newFromOutputStream(arena, output)
            when (format) {
                ConversionFormat.JPEG -> {
                    val opaque =
                        if (image.hasAlpha()) {
                            image.flatten(
                                VipsOption.ArrayDouble("background", WHITE),
                            )
                        } else {
                            image
                        }
                    opaque.jpegsaveTarget(target, VipsOption.Int("Q", JPEG_QUALITY))
                }

                ConversionFormat.PNG -> {
                    image.pngsaveTarget(target)
                }
            }
        }
    }

    private fun load(
        arena: Arena,
        file: Path,
        format: ImageFormat,
    ): VImage {
        val path = file.toString()
        return when (format) {
            ImageFormat.JPEG -> VImage.jpegload(arena, path)
            ImageFormat.PNG -> VImage.pngload(arena, path)
            ImageFormat.GIF -> VImage.gifload(arena, path)
            ImageFormat.WEBP -> VImage.webpload(arena, path)
            ImageFormat.AVIF -> VImage.heifload(arena, path)
        }
    }

    /** Runs [work] with a memory arena that is closed afterwards; libvips errors become [UnreadableImageException]. */
    private fun <T> vips(work: (Arena) -> T): T {
        val result = AtomicReference<Result<T>>()
        Vips.run { arena -> result.set(runCatching { work(arena) }) }
        return result.get().getOrElse { e ->
            if (e is VipsError) throw UnreadableImageException("libvips could not process the image", e)
            throw e
        }
    }

    private companion object {
        const val ORIENTATION = "orientation"
        const val PAGES = "n-pages"

        /** VipsSize DOWN: only make images smaller, never larger. */
        const val SIZE_DOWN = 2

        /** VipsFailOn TRUNCATED: a cut-off or broken file is an error, not a grey area in the picture. */
        const val FAIL_ON_TRUNCATED = 1

        /** VipsForeignKeep ICC: keep only the colour profile. */
        const val KEEP_ICC = 8

        /** Previews are limited by width only. */
        const val UNLIMITED = 10_000_000
        const val PREVIEW_QUALITY = 80
        const val JPEG_QUALITY = 92
        val WHITE = listOf(255.0, 255.0, 255.0)
    }
}
