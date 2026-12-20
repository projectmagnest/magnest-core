package io.projectmagnest.core.storage

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.longs.shouldBeGreaterThan
import io.kotest.matchers.shouldBe
import io.projectmagnest.core.storage.api.DiskFullException
import io.projectmagnest.core.storage.api.DiskSpace
import io.projectmagnest.core.storage.api.DiskState
import io.projectmagnest.core.storage.api.ImageUploads
import io.projectmagnest.core.testing.ComponentTest
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.test.context.TestPropertySource
import java.nio.file.Files
import java.nio.file.Path

/** Free space measured on the real disk, with thresholds no test machine meets (CORE-IMG-11, 12). */
@ComponentTest
@TestPropertySource(
    properties = [
        "magnest.storage.full-space=1000000TB",
        "magnest.storage.database-dir=\${java.io.tmpdir}",
    ],
)
class DiskFullComponentTest(
    @Autowired private val disk: DiskSpace,
    @Autowired private val uploads: ImageUploads,
) {
    @Test
    @Tag("CORE-IMG-12")
    fun `below the full threshold nothing new is received`() {
        val status = disk.status()

        status.state shouldBe DiskState.FULL
        status.totalBytes shouldBeGreaterThan 0
        shouldThrow<DiskFullException> { uploads.receive(png()) }
    }
}

@ComponentTest
@TestPropertySource(properties = ["magnest.storage.low-space=1000000TB", "magnest.storage.low-space-percent=100"])
class DiskLowComponentTest(
    @Autowired private val disk: DiskSpace,
    @Autowired private val uploads: ImageUploads,
) {
    @Test
    @Tag("CORE-IMG-11")
    fun `low space warns, saving still works`() {
        disk.status().state shouldBe DiskState.LOW

        uploads.discard(uploads.receive(png()))
    }
}

private fun png() =
    Files.newInputStream(Path.of(DiskFullComponentTest::class.java.getResource("/images/small.png")!!.toURI()))
