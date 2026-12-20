package io.projectmagnest.core.content.domain

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import java.time.Instant

class ContentRulesTest {
    @Test
    @Tag("CORE-COL-3")
    fun `collection names are trimmed, required, at most 100 characters and not built-in`() {
        CollectionName.of("  Night skies ").value shouldBe "Night skies"
        CollectionName.of("x".repeat(100)).value.length shouldBe 100
        CollectionName.of("Unsorted things").value shouldBe "Unsorted things"
        shouldThrow<CollectionNameInvalidException> { CollectionName.of("  ") }
        shouldThrow<CollectionNameInvalidException> { CollectionName.of("x".repeat(101)) }
        shouldThrow<CollectionNameReservedException> { CollectionName.of(" UNSORTED ") }
        shouldThrow<CollectionNameReservedException> { CollectionName.of("Magpie") }
    }

    @Test
    @Tag("CORE-COL-7")
    fun `a restored collection whose name is taken gets the first free number, still within 100 characters`() {
        val autumn = CollectionName.of("Autumn palette")
        autumn.firstFree(setOf("spring")).value shouldBe "Autumn palette"
        autumn.firstFree(setOf("autumn palette", "autumn palette 2")).value shouldBe "Autumn palette 3"
        val long = CollectionName.of("x".repeat(100))
        long.firstFree(setOf("x".repeat(100))).value shouldBe "x".repeat(98) + " 2"
    }

    @Test
    @Tag("CORE-ITEM-3")
    fun `titles and descriptions are optional, trimmed and limited, counted in characters`() {
        ItemTitle.ofOptional(null) shouldBe null
        ItemTitle.ofOptional("   ") shouldBe null
        ItemTitle.ofOptional(" Moon ") shouldBe "Moon"
        ItemTitle.ofOptional("🌙".repeat(200)) shouldBe "🌙".repeat(200)
        shouldThrow<TitleInvalidException> { ItemTitle.ofOptional("t".repeat(201)) }
        ItemDescription.ofOptional("d".repeat(2000))!!.length shouldBe 2000
        shouldThrow<DescriptionInvalidException> { ItemDescription.ofOptional("d".repeat(2001)) }
        CollectionDescription.ofOptional("") shouldBe null
        shouldThrow<CollectionDescriptionInvalidException> { CollectionDescription.ofOptional("d".repeat(2001)) }
    }

    @Test
    @Tag("CORE-IMG-10")
    fun `upload file names lose folders and control characters`() {
        UploadFileName.ofOptional("C:\\photos\\beach.jpg") shouldBe "beach.jpg"
        UploadFileName.ofOptional("/home/mark/sun\u0000set .png ") shouldBe "sunset .png"
        UploadFileName.ofOptional("folder/") shouldBe null
        UploadFileName.ofOptional(null) shouldBe null
        shouldThrow<FileNameInvalidException> { UploadFileName.ofOptional("a".repeat(256)) }
    }

    @Test
    fun `a selection has 1 to 500 different items`() {
        ItemSelection.of(listOf(1, 1, 2)) shouldBe setOf(1, 2)
        shouldThrow<TooManyItemsException> { ItemSelection.of(emptyList<Int>()) }
        shouldThrow<TooManyItemsException> { ItemSelection.of((1..501).toList()) }
        ItemSelection.of((1..500).toList()).size shouldBe 500
    }

    @Test
    @Tag("CORE-ITEM-6")
    fun `downloads are named after the title, the uploaded name or the date, safe for file systems`() {
        val saved = Instant.parse("2026-12-01T10:15:30Z")
        DownloadName.of("Moon: over/the bay?", "IMG_1.JPG", saved, "jpg") shouldBe "Moon_ over_the bay_.jpg"
        DownloadName.of(null, "IMG_1.JPG", saved, "png") shouldBe "IMG_1.png"
        DownloadName.of(null, "noextension", saved, "gif") shouldBe "noextension.gif"
        DownloadName.of(null, null, saved, "webp") shouldBe "Image 2026-12-01 10.15.30.webp"
        DownloadName.of("...", "..", saved, "jpg") shouldBe "Image 2026-12-01 10.15.30.jpg"
        DownloadName.of("t".repeat(200), null, saved, "jpg").length shouldBe 154
    }

    @Test
    fun `image kinds map to their stored names and extensions`() {
        ImageKind.entries.forEach { ImageKind.ofStored(it.stored) shouldBe it }
        ImageKind.JPEG.extension shouldBe "jpg"
        Neighbours.NONE shouldBe Neighbours(null, null)
    }

    @Test
    @Tag("CORE-TRASH-6")
    fun `the trash keeps things 2 to 90 days and fixes the final date when something is moved`() {
        listOf(1, 0, -3, 91).forEach { days -> shouldThrow<IllegalArgumentException> { TrashPeriod(days) } }
        TrashPeriod(2).days shouldBe 2
        TrashPeriod(90).days shouldBe 90
        val now = Instant.parse("2026-12-18T09:30:00Z")
        TrashPeriod(30).movedAt(now) shouldBe TrashDates(now, Instant.parse("2027-01-17T09:30:00Z"))
        TrashPeriod.DEFAULT_DAYS shouldBe 30
    }
}
