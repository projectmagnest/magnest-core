package io.projectmagnest.core.storage

import io.projectmagnest.core.storage.adapter.outbound.image.VipsImageProcessor
import io.projectmagnest.core.storage.api.CompressionSettings
import io.projectmagnest.core.storage.api.ImageFormat
import io.projectmagnest.core.storage.domain.Compression
import io.projectmagnest.core.storage.domain.ImageSniffer
import io.projectmagnest.core.storage.domain.SniffedFormat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name

/**
 * Not a test of rules: measures compressed sizes on a folder of real images with the server's own processor and size
 * rule (PRD saving images, technical notes). Runs only when `MAGNEST_SIZE_TEST_DIR` names a folder:
 * `MAGNEST_SIZE_TEST_DIR=~/images ./gradlew :modules:storage:storage-impl:componentTest --tests '*CompressionSizeReport*' --rerun` (`--rerun`: Gradle does not see the folder as an input).
 * The table goes to `build/reports/compression-sizes.md`.
 */
@EnabledIfEnvironmentVariable(named = "MAGNEST_SIZE_TEST_DIR", matches = ".+")
class CompressionSizeReport {
    private val processor = VipsImageProcessor()

    @Test
    fun `report compressed sizes`() {
        val dir = Path.of(System.getenv("MAGNEST_SIZE_TEST_DIR"))
        val work = Files.createTempDirectory("magnest-sizes")
        val sides = listOf(1024, 1080, 1280)
        val qualities = listOf(90, 95, 100)
        val header = sides.flatMap { s -> qualities.map { q -> "$s/$q" } }
        val rows =
            mutableListOf(
                "| Image | Pixels | Original | Target at 1024 | ${header.joinToString(" | ")} | Estimate 1024/95 |",
            )
        rows += "|" + " --- |".repeat(header.size + 5)
        dir.listDirectoryEntries().filter { Files.isRegularFile(it) }.sortedBy { it.name }.forEach { file ->
            val format = formatOf(file) ?: return@forEach
            val info = processor.inspect(file, format)
            val (w, h) = info.shownWidth to info.shownHeight
            val original = Files.size(file)
            val sizes =
                sides.flatMap { side ->
                    qualities.map { quality ->
                        val settings = CompressionSettings(side, quality)
                        val (bw, bh) = Compression.targetSize(w, h, settings)
                        val target = work.resolve("${file.name}-$side-$quality.webp")
                        processor.compress(file, target, bw, bh, quality)
                        val size = Files.size(target)
                        if (Compression.keepCompressed(size, original)) kb(size) else "${kb(size)} (kept original)"
                    }
                }
            val (tw, th) = Compression.targetSize(w, h, CompressionSettings(1024, 95))
            val estimate = Compression.estimateSize(w, h, CompressionSettings(1024, 95))
            rows +=
                "| ${file.name} | $w × $h | ${kb(
                    original,
                )} | $tw × $th | ${sizes.joinToString(" | ")} | ${kb(estimate)} |"
        }
        val report = rows.joinToString("\n")
        val out = Path.of("build/reports/compression-sizes.md")
        Files.createDirectories(out.parent)
        Files.writeString(out, report + "\n")
        println(report)
    }

    private fun formatOf(file: Path): ImageFormat? {
        val head = Files.newInputStream(file).use { it.readNBytes(ImageSniffer.HEADER_SIZE) }
        return (ImageSniffer.sniff(head) as? SniffedFormat.Supported)?.format
    }

    private fun kb(bytes: Long) = "${bytes / 1024} KB"
}
