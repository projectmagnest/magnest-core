package io.projectmagnest.core.storage

import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.projectmagnest.core.storage.adapter.inbound.schedule.StorageCleanupJob
import io.projectmagnest.core.storage.api.FileRelease
import io.projectmagnest.core.storage.api.FileUsage
import io.projectmagnest.core.storage.api.FileVariant
import io.projectmagnest.core.storage.api.ImageUploads
import io.projectmagnest.core.storage.api.SaveMode
import io.projectmagnest.core.storage.api.StoredFileId
import io.projectmagnest.core.storage.api.StoredFiles
import io.projectmagnest.core.testing.ComponentTest
import org.jooq.DSLContext
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.context.annotation.Bean
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.ConcurrentHashMap

/** The daily removal of files nothing uses any more, with the real database and media folder. */
@ComponentTest
class StorageCleanupComponentTest(
    @Autowired private val uploads: ImageUploads,
    @Autowired private val files: StoredFiles,
    @Autowired private val job: StorageCleanupJob,
    @Autowired private val dsl: DSLContext,
    @Autowired private val release: FileRelease,
) {
    @Test
    @Tag("CORE-TRASH-4")
    fun `released files go at once unless still used or saved in the last hour`() {
        val unused = save("small.png")
        val used = save("still.gif")
        val justSaved = save("still.webp")
        USED += used
        claimHoursAgo(unused, 2)
        claimHoursAgo(used, 2)

        release.releaseIfUnused(listOf(unused, used, justSaved, unused)) shouldBe 1

        files.open(unused, FileVariant.STORED).shouldBeNull()
        files.open(unused, FileVariant.SMALL).shouldBeNull()
        files.open(used, FileVariant.STORED).shouldNotBeNull()
        files.open(justSaved, FileVariant.STORED).shouldNotBeNull()
        release.releaseIfUnused(emptyList()) shouldBe 0
    }

    @Test
    @Tag("CORE-COMP-3")
    fun `a replaced original goes at once unless still used or saved in the last few minutes`() {
        val replaced = save("small.png")
        val shared = save("still.gif")
        val justSaved = save("still.webp")
        USED += shared
        claimMinutesAgo(replaced, 11)
        claimMinutesAgo(shared, 11)
        claimMinutesAgo(justSaved, 9)

        files.releaseReplaced(replaced) shouldBe Files.size(fixture("small.png"))
        files.releaseReplaced(shared) shouldBe 0
        files.releaseReplaced(justSaved) shouldBe 0
        files.releaseReplaced(replaced) shouldBe 0

        files.open(replaced, FileVariant.STORED).shouldBeNull()
        files.open(shared, FileVariant.STORED).shouldNotBeNull()
        files.open(justSaved, FileVariant.STORED).shouldNotBeNull()
    }

    @Test
    fun `removes a file that no item uses a day after it was last saved, and keeps used ones`() {
        // given
        val unused = save("small.png")
        val used = save("still.gif")
        val recent = save("still.webp")
        USED += used
        claimDaysAgo(unused, 2)
        claimDaysAgo(used, 2)

        // when
        job.run()

        // then
        files.open(unused, FileVariant.STORED).shouldBeNull()
        files.open(unused, FileVariant.SMALL).shouldBeNull()
        files.findByFingerprint(sha256Of("small.png")) shouldBe emptySet()
        files.open(used, FileVariant.STORED).shouldNotBeNull()
        files.open(recent, FileVariant.STORED).shouldNotBeNull()
    }

    @Test
    fun `saving the same content again protects an old unused file`() {
        val file = save("animated.webp")
        claimDaysAgo(file, 2)

        save("animated.webp") shouldBe file
        job.run()

        files.open(file, FileVariant.STORED).shouldNotBeNull()
    }

    private fun save(fixture: String): StoredFileId =
        uploads.store(uploads.receive(Files.newInputStream(fixture(fixture))), SaveMode.ORIGINAL, SETTINGS).id

    private fun claimHoursAgo(
        id: StoredFileId,
        hours: Int,
    ) {
        dsl
            .execute(
                "UPDATE storage.stored_file SET claimed_at = now() - make_interval(hours => ?) WHERE id = ?",
                hours,
                id.value,
            ).shouldBe(1)
    }

    private fun claimMinutesAgo(
        id: StoredFileId,
        minutes: Int,
    ) {
        dsl
            .execute(
                "UPDATE storage.stored_file SET claimed_at = now() - make_interval(mins => ?) WHERE id = ?",
                minutes,
                id.value,
            ).shouldBe(1)
    }

    private fun claimDaysAgo(
        id: StoredFileId,
        days: Int,
    ) {
        dsl
            .execute(
                "UPDATE storage.stored_file SET claimed_at = now() - make_interval(days => ?) WHERE id = ?",
                days,
                id.value,
            ).shouldBe(1)
    }

    private fun sha256Of(fixture: String): String =
        java.util.HexFormat
            .of()
            .formatHex(
                java.security.MessageDigest
                    .getInstance("SHA-256")
                    .digest(Files.readAllBytes(fixture(fixture))),
            )

    private fun fixture(name: String): Path = Path.of(javaClass.getResource("/images/$name")!!.toURI())

    @TestConfiguration
    class Usage {
        /** Content's answer in this test: only the files in [USED] are used. */
        @Bean
        fun fileUsage() = FileUsage { ids -> ids.filter { it in USED }.toSet() }
    }

    private companion object {
        val USED: MutableSet<StoredFileId> = ConcurrentHashMap.newKeySet()
    }
}
