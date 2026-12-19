package io.projectmagnest.core.storage.adapter.outbound.file

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.projectmagnest.core.storage.config.MediaFolderFailureAnalyzer
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path

@Tag("CORE-START-1")
class MediaFolderTest {
    @TempDir
    lateinit var dir: Path

    @Test
    fun `the configured folder is created and left clean`() {
        val folder = MediaFolder(dir.resolve("media")).prepare()

        Files.isDirectory(folder.path) shouldBe true
        Files.list(folder.path).use { it.toList() }.shouldBeEmpty()
    }

    @Test
    fun `a folder that cannot be written stops the start with an explanation`() {
        val blocker = Files.writeString(dir.resolve("file"), "not a folder")

        val failure = shouldThrow<MediaFolderUnavailableException> { MediaFolder(blocker.resolve("media")).prepare() }

        val analysis = MediaFolderFailureAnalyzer().analyze(failure, failure)
        analysis.description shouldContain "cannot be written"
        analysis.action shouldContain "MAGNEST_MEDIA_DIR"
    }
}
