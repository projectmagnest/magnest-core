package io.projectmagnest.core.content.application.usecase

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import io.mockk.verifyOrder
import io.projectmagnest.core.common.paging.Page
import io.projectmagnest.core.common.paging.PageRequest
import io.projectmagnest.core.content.application.port.CollectionRepository
import io.projectmagnest.core.content.application.port.CollectionVisibility
import io.projectmagnest.core.content.application.port.ContentCleanupRepository
import io.projectmagnest.core.content.application.port.ItemListings
import io.projectmagnest.core.content.application.port.ItemRepository
import io.projectmagnest.core.content.application.port.TrashRepository
import io.projectmagnest.core.content.domain.Collection
import io.projectmagnest.core.content.domain.CollectionEntry
import io.projectmagnest.core.content.domain.CollectionName
import io.projectmagnest.core.content.domain.CollectionNotFoundException
import io.projectmagnest.core.content.domain.CollectionRef
import io.projectmagnest.core.content.domain.DeletedImages
import io.projectmagnest.core.content.domain.Duplicate
import io.projectmagnest.core.content.domain.Grid
import io.projectmagnest.core.content.domain.ImageFile
import io.projectmagnest.core.content.domain.ImageItem
import io.projectmagnest.core.content.domain.ImageKind
import io.projectmagnest.core.content.domain.ItemNotFoundException
import io.projectmagnest.core.content.domain.LibraryCounts
import io.projectmagnest.core.content.domain.Neighbours
import io.projectmagnest.core.content.domain.NewImage
import io.projectmagnest.core.content.domain.PreviewNotFoundException
import io.projectmagnest.core.content.domain.SaveSettings
import io.projectmagnest.core.content.domain.TrashDates
import io.projectmagnest.core.content.domain.TrashPeriod
import io.projectmagnest.core.storage.api.ConversionFormat
import io.projectmagnest.core.storage.api.FileContent
import io.projectmagnest.core.storage.api.FileRelease
import io.projectmagnest.core.storage.api.FileVariant
import io.projectmagnest.core.storage.api.ImageFormat
import io.projectmagnest.core.storage.api.ImageUploads
import io.projectmagnest.core.storage.api.ReceivedImage
import io.projectmagnest.core.storage.api.SaveMode
import io.projectmagnest.core.storage.api.StoredFileId
import io.projectmagnest.core.storage.api.StoredFiles
import io.projectmagnest.core.storage.api.StoredImage
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import java.io.ByteArrayOutputStream
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID

class ContentUseCasesTest {
    private val now = Instant.parse("2026-12-01T10:00:00.123456789Z")
    private val clock = Clock.fixed(now, ZoneOffset.UTC)
    private val owner = UUID.randomUUID()
    private val items = mockk<ItemRepository>(relaxed = true)
    private val listings = mockk<ItemListings>(relaxed = true)
    private val collections = mockk<CollectionRepository>(relaxed = true)
    private val visibility = mockk<CollectionVisibility>(relaxed = true)
    private val uploads = mockk<ImageUploads>(relaxed = true)
    private val files = mockk<StoredFiles>(relaxed = true)
    private val received = ReceivedImage(UUID.randomUUID(), "ab", 5, ImageFormat.PNG, 10, 20, false)
    private val file = ImageFile(UUID.randomUUID(), ImageKind.PNG, 10, 20, 5, false, false)
    private val period = TrashPeriod(14)
    private val image = ImageItem(UUID.randomUUID(), owner, "Moon", null, "moon.png", null, file, now)

    private fun upload(
        saveDuplicates: Boolean = false,
        collectionId: UUID? = null,
    ) = UploadImageUseCase(uploads, files, items, collections, mockk(relaxed = true), InMemoryUploadRequests(), {
        SaveSettings.DEFAULT
    }, clock).execute(
        UploadImageCommand(owner, "x".byteInputStream(), SaveMode.ORIGINAL, collectionId, saveDuplicates, " a.png "),
    )

    private fun receivesAndStores() {
        every { uploads.receive(any()) } returns received
        every { uploads.store(received, SaveMode.ORIGINAL, any()) } returns
            StoredImage(StoredFileId(file.fileId), "ab", "ab", 5, ImageFormat.PNG, 10, 20, false, false)
    }

    @Test
    @Tag("CORE-IMG-7")
    fun `a duplicate is held back and its upload thrown away`() {
        receivesAndStores()
        val stored = StoredFileId(UUID.randomUUID())
        every { files.findByFingerprint("ab") } returns setOf(stored)
        every { items.findDuplicate(owner, setOf(stored.value)) } returns Duplicate(image.id, now)

        upload().shouldBeInstanceOf<UploadImageResult.HeldBack>().duplicate.itemId shouldBe image.id
        verify { uploads.discard(received) }
        verify(exactly = 0) { uploads.store(any(), any(), any()) }
    }

    @Test
    @Tag("CORE-IMG-7")
    fun `a new file, or a duplicate on request, is stored and recorded at the current microsecond`() {
        receivesAndStores()
        every { files.findByFingerprint("ab") } returns emptySet()
        val recorded = slot<NewImage>()
        every { items.insertImage(capture(recorded), null) } returns true

        val saved = upload().shouldBeInstanceOf<UploadImageResult.Saved>().image
        saved.fileName shouldBe "a.png"
        saved.savedAt shouldBe Instant.parse("2026-12-01T10:00:00.123456Z")
        recorded.captured.file shouldBe file

        upload(saveDuplicates = true).shouldBeInstanceOf<UploadImageResult.Saved>()
        verify(exactly = 1) { files.findByFingerprint(any()) }
    }

    @Test
    @Tag("CORE-IMG-2")
    fun `a collection that is gone before or after processing is answered as not found`() {
        receivesAndStores()
        val gone = UUID.randomUUID()
        every { collections.exists(owner, gone) } returns false
        shouldThrow<CollectionNotFoundException> { upload(collectionId = gone) }
        verify(exactly = 0) { uploads.receive(any()) }

        val trashedMeanwhile = UUID.randomUUID()
        every { collections.exists(owner, trashedMeanwhile) } returns true
        every { items.insertImage(any(), trashedMeanwhile) } returns false
        shouldThrow<CollectionNotFoundException> { upload(saveDuplicates = true, collectionId = trashedMeanwhile) }
    }

    @Test
    @Tag("CORE-COL-6")
    fun `undo puts images back at their old time, never in the future, and refuses others' images`() {
        val id = UUID.randomUUID()
        val (a, b) = UUID.randomUUID() to UUID.randomUUID()
        val earlier = Instant.parse("2026-11-01T08:00:00Z")
        every { collections.exists(owner, id) } returns true
        val times = slot<List<CollectionEntry>>()
        every { collections.addItems(owner, id, capture(times)) } returns true
        val useCase = CollectionsUseCase(collections, listings, visibility, period, clock)

        useCase.add(owner, id, listOf(CollectionEntry(a, earlier), CollectionEntry(b, now.plusSeconds(60))))
        times.captured shouldBe
            listOf(CollectionEntry(a, earlier), CollectionEntry(b, Instant.parse("2026-12-01T10:00:00.123456Z")))

        every { collections.addItems(owner, id, any()) } returns false
        shouldThrow<ItemNotFoundException> { useCase.add(owner, id, listOf(CollectionEntry(a, null))) }
        every { collections.exists(owner, id) } returns false
        shouldThrow<CollectionNotFoundException> { useCase.add(owner, id, listOf(CollectionEntry(a, null))) }
        shouldThrow<CollectionNotFoundException> { useCase.remove(owner, id, listOf(a)) }
        shouldThrow<CollectionNotFoundException> { useCase.items(owner, id, PageRequest.of(null, null)) }
    }

    @Test
    @Tag("CORE-COL-5")
    fun `collections that are gone are not found for reading, changing or the trash`() {
        val id = UUID.randomUUID()
        every { collections.find(owner, id) } returns null
        every { collections.update(owner, id, any(), any()) } returns false
        every { collections.trash(owner, id, any()) } returns false
        val useCase = CollectionsUseCase(collections, listings, visibility, period, clock)

        shouldThrow<CollectionNotFoundException> { useCase.get(owner, id) }
        shouldThrow<CollectionNotFoundException> { useCase.update(owner, id, CollectionCommand("Skies", null)) }
        shouldThrow<CollectionNotFoundException> { useCase.trash(owner, id) }

        val collection = Collection(id, "Skies", null, now, 0, emptyList())
        every { collections.find(owner, any()) } returns collection
        useCase.create(owner, CollectionCommand(" Skies ", "")) shouldBe collection
        verify { collections.insert(any(), owner, CollectionName.of("Skies"), null, any()) }
        every { collections.list(owner, any()) } returns Page(listOf(collection), null)
        useCase.list(owner, PageRequest.of(null, null)).items shouldBe listOf(collection)
    }

    @Test
    @Tag("CORE-ITEM-2")
    fun `the item view brings collections and the neighbours of the grid it was opened from`() {
        val skies = UUID.randomUUID()
        every { items.findImage(owner, image.id) } returns image
        every { items.collectionsOf(image.id) } returns listOf(CollectionRef(skies, "Skies"))
        every { listings.neighbours(image, Grid.Library) } returns Neighbours(null, UUID(0, 1))
        every { collections.exists(owner, skies) } returns false
        val useCase = ItemsUseCase(items, listings, collections, mockk(relaxed = true), period, clock)

        useCase.get(owner, image.id, Grid.Library).neighbours.next shouldBe UUID(0, 1)
        useCase.get(owner, image.id, null).neighbours shouldBe Neighbours.NONE
        shouldThrow<CollectionNotFoundException> { useCase.get(owner, image.id, Grid.InCollection(skies)) }
        every { items.findImage(owner, image.id) } returns null
        shouldThrow<ItemNotFoundException> { useCase.get(owner, image.id, null) }
        every { items.updateDetails(owner, image.id, "T", null, any()) } returns false
        shouldThrow<ItemNotFoundException> { useCase.updateDetails(owner, image.id, " T ", " ") }

        every { items.countInCollections(owner, setOf(image.id)) } returns 1
        useCase.countInCollections(owner, listOf(image.id, image.id)) shouldBe 1
        useCase.trash(owner, listOf(image.id))
        val movedAt = Instant.parse("2026-12-01T10:00:00.123456Z")
        verify {
            items.trash(
                owner,
                setOf(image.id),
                TrashDates(movedAt, Instant.parse("2026-12-15T10:00:00.123456Z")),
            )
        }
    }

    @Test
    @Tag("CORE-ITEM-6")
    fun `files are opened only for the owner, previews only when they exist, downloads named and converted`() {
        val useCase = ItemFilesUseCase(items, files)
        every { items.findImage(owner, image.id) } returns image
        val content = FileContent(1, "image/png") { "p".byteInputStream() }
        every { files.open(StoredFileId(file.fileId), FileVariant.STORED) } returns content
        every { files.open(StoredFileId(file.fileId), FileVariant.ANIMATED) } returns null
        every { files.convert(StoredFileId(file.fileId), ConversionFormat.JPEG, any()) } answers {
            thirdArg<java.io.OutputStream>().write("j".toByteArray())
        }

        useCase.file(owner, image.id) shouldBe content
        shouldThrow<PreviewNotFoundException> { useCase.preview(owner, image.id, FileVariant.ANIMATED) }
        shouldThrow<IllegalArgumentException> { useCase.preview(owner, image.id, FileVariant.STORED) }
        useCase.download(owner, image.id, null).shouldBeInstanceOf<DownloadResult.Stored>().name shouldBe "Moon.png"
        val converted =
            useCase
                .download(
                    owner,
                    image.id,
                    ConversionFormat.JPEG,
                ).shouldBeInstanceOf<DownloadResult.Converted>()
        converted.name shouldBe "Moon.jpg"
        ByteArrayOutputStream().also(converted.writeTo).toString() shouldBe "j"

        every { items.findImage(owner, image.id) } returns null
        shouldThrow<ItemNotFoundException> { useCase.file(owner, image.id) }
    }

    @Test
    fun `the library, Unsorted and their counts come from the listings`() {
        val page = Page(listOf(image), null)
        every { listings.library(owner, any()) } returns page
        every { listings.unsorted(owner, any()) } returns Page.empty()
        every { listings.counts(owner) } returns LibraryCounts(1, 0)
        val useCase = LibraryUseCase(listings)
        useCase.library(owner, PageRequest.of(null, null)) shouldBe page
        useCase.unsorted(owner, PageRequest.of(null, null)).items shouldBe emptyList()
        useCase.counts(owner) shouldBe LibraryCounts(1, 0)
    }

    @Test
    @Tag("CORE-TRASH-5")
    fun `what is due leaves the trash in batches with its files released, and a removed account takes everything`() {
        val cleanup = mockk<ContentCleanupRepository>(relaxed = true)
        val release = mockk<FileRelease>(relaxed = true)
        val (f1, f2) = UUID.randomUUID() to UUID.randomUUID()
        every { cleanup.deleteItemsDue(now, 500) } returnsMany
            listOf(DeletedImages(500, setOf(f1)), DeletedImages(500, emptySet()), DeletedImages(3, setOf(f2)))
        every { cleanup.deleteCollectionsDue(now, 500) } returns 2
        val useCase = PurgeContentUseCase(cleanup, release, InMemoryUploadRequests(), mockk(relaxed = true), clock)

        useCase.purgeTrash() shouldBe PurgeContentResult(1003, 2)
        verify(exactly = 1) { release.releaseIfUnused(listOf(StoredFileId(f1))) }
        verify(exactly = 1) { release.releaseIfUnused(listOf(StoredFileId(f2))) }
        useCase.purgeOwner(owner)
        verify { cleanup.deleteEverythingOf(owner) }

        every { items.filesInUse(setOf(file.fileId)) } returns setOf(file.fileId)
        FileUsageUseCase(items, { emptyMap() }).inUse(setOf(file.fileId)) shouldBe setOf(file.fileId)
    }

    @Test
    @Tag("CORE-TRASH-4")
    fun `deleting forever releases the files after the rows, and a failing release does not undo it`() {
        val trash = mockk<TrashRepository>(relaxed = true)
        val release = mockk<FileRelease>()
        val useCase = TrashUseCase(trash, items, files, release, period)
        every { trash.deleteImages(owner, setOf(image.id)) } returns setOf(file.fileId)
        every { release.releaseIfUnused(any()) } throws IllegalStateException("disk gone")

        useCase.deleteImagesForever(owner, listOf(image.id))
        verifyOrder {
            trash.deleteImages(owner, setOf(image.id))
            release.releaseIfUnused(listOf(StoredFileId(file.fileId)))
        }

        every { trash.deleteImagesOf(owner, 500) } returnsMany
            listOf(DeletedImages(500, emptySet()), DeletedImages(1, emptySet()))
        every { trash.deleteCollectionsOf(owner, 500) } returnsMany listOf(500, 0)
        useCase.empty(owner)
        verify(exactly = 2) { trash.deleteImagesOf(owner, 500) }
        verify(exactly = 2) { trash.deleteCollectionsOf(owner, 500) }

        every { trash.deleteCollection(owner, image.id) } returns false
        shouldThrow<CollectionNotFoundException> { useCase.deleteCollectionForever(owner, image.id) }
        every { trash.findImage(owner, image.id) } returns null
        shouldThrow<ItemNotFoundException> { useCase.image(owner, image.id) }
        shouldThrow<ItemNotFoundException> { useCase.preview(owner, image.id, FileVariant.SMALL) }
        shouldThrow<IllegalArgumentException> { useCase.preview(owner, image.id, FileVariant.STORED) }
        useCase.summary(owner).period.days shouldBe 14
    }
}
