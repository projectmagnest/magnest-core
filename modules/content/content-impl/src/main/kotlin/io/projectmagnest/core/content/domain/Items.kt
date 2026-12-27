package io.projectmagnest.core.content.domain

import java.time.Instant
import java.util.UUID

/** Formats of stored images, as content keeps them (`content.image_item.format`). */
enum class ImageKind(
    val extension: String,
) {
    JPEG("jpg"),
    PNG("png"),
    GIF("gif"),
    WEBP("webp"),
    AVIF("avif"),
    ;

    val stored: String get() = name.lowercase()

    companion object {
        fun ofStored(value: String): ImageKind = entries.first { it.stored == value }
    }
}

/**
 * The stored file of an image item, described as it is stored (CORE-ITEM-5).
 *
 * @property compression how it was compressed; `null` for the original (CORE-COMP-1)
 */
data class ImageFile(
    val fileId: UUID,
    val format: ImageKind,
    val width: Int,
    val height: Int,
    val size: Long,
    val animated: Boolean,
    val animatedPreview: Boolean,
    val compression: CompressionInfo? = null,
)

/**
 * A new image item, about to be recorded.
 *
 * @property idempotencyKey the request's `Idempotency-Key`: recorded with the item, in the same transaction
 */
data class NewImage(
    val id: UUID,
    val owner: UUID,
    val file: ImageFile,
    val fileName: String?,
    val savedAt: Instant,
    val sourceUrl: String? = null,
    val screenshot: Boolean = false,
    val idempotencyKey: UUID? = null,
    val screenshotApp: String? = null,
)

/**
 * An image of a user as grids and the item view show it.
 *
 * @property addedAt when it was added to a collection; only in a collection's grid
 */
data class ImageItem(
    val id: UUID,
    val owner: UUID,
    val title: String?,
    val description: String?,
    val fileName: String?,
    val sourceUrl: String?,
    val file: ImageFile,
    val savedAt: Instant,
    val addedAt: Instant? = null,
    val screenshot: Boolean = false,
    val keepOriginal: Boolean = false,
    /** The app a screenshot was taken in, if the phone knew it (MOB-IMG-4). */
    val screenshotApp: String? = null,
)

/** The image a user already has with exactly the same file (CORE-IMG-7). */
data class Duplicate(
    val itemId: UUID,
    val savedAt: Instant,
    /** When the image is hidden from the library: the hidden collection it was added to last (CORE-HID-5). */
    val hiddenIn: UUID? = null,
)

/** A collection as lists and pages show it. */
data class Collection(
    val id: UUID,
    val name: String,
    val description: String?,
    val createdAt: Instant,
    val imageCount: Long,
    val newestImages: List<ImageItem>,
    /** How many sections it has (CORE-SEC-1). */
    val sectionCount: Long = 0,
    /** Of [imageCount], the images in no section (CORE-SEC-2). */
    val imagesOutsideSections: Long = imageCount,
    /** Hidden from the library (CORE-HID-1). */
    val hidden: Boolean = false,
)

/** What moving a collection to the trash would do with its images (CORE-HID-6). */
data class CollectionTrashCheck(
    val imageCount: Long,
    val imagesInNoOtherCollection: Long,
)

/** A collection an item is in, for the item view (CORE-ITEM-4), with the image's section there (CORE-SEC-6). */
data class CollectionRef(
    val id: UUID,
    val name: String,
    val section: SectionRef? = null,
    /** Hidden from the library (CORE-HID-5), for the save popups. */
    val hidden: Boolean = false,
)

/**
 * An image put into or taken out of a collection, with the time it had been added and its section (for "Undo",
 * CORE-COL-6).
 */
data class CollectionEntry(
    val itemId: UUID,
    val addedAt: Instant?,
    val sectionId: UUID? = null,
)

/** Counts for the library and Unsorted. */
data class LibraryCounts(
    val images: Long,
    val unsorted: Long,
)

/** The grid an item was opened from; its order gives the previous and next item (CORE-ITEM-2). */
sealed interface Grid {
    data object Library : Grid

    data object Unsorted : Grid

    data class InCollection(
        val collectionId: UUID,
    ) : Grid

    /** The images of one section (CORE-SEC-3). */
    data class InSection(
        val collectionId: UUID,
        val sectionId: UUID,
    ) : Grid

    /** The images of a collection that are in no section (CORE-SEC-2). */
    data class OutsideSections(
        val collectionId: UUID,
    ) : Grid
}

/** The items before and after one item in a grid's order. */
data class Neighbours(
    val previous: UUID?,
    val next: UUID?,
    /** The image's place in the grid, from 1 (MOB-LIB-7); `null` when it is not in that grid. */
    val position: Long? = null,
    /** How many images the grid holds; `null` like [position]. */
    val count: Long? = null,
) {
    companion object {
        val NONE = Neighbours(null, null)
    }
}
