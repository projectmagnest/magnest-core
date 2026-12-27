package io.projectmagnest.core.content.domain

import java.time.Duration
import java.time.Instant
import java.util.UUID

/**
 * How long this server keeps things in the trash (CORE-TRASH-6): 2 to 90 days, for all users. The trash cannot be
 * turned off.
 */
@JvmInline
value class TrashPeriod(
    val days: Int,
) {
    init {
        require(days in RANGE) { "The trash keeps things for $MIN_DAYS to $MAX_DAYS days, not $days" }
    }

    /** The dates of something moved to the trash at [now]; the final date never moves afterwards. */
    fun movedAt(now: Instant): TrashDates = TrashDates(now, now.plus(Duration.ofDays(days.toLong())))

    companion object {
        const val MIN_DAYS = 2
        const val MAX_DAYS = 90
        const val DEFAULT_DAYS = 30
        val RANGE = MIN_DAYS..MAX_DAYS
    }
}

/** When something was moved to the trash and when it is deleted for good (CORE-TRASH-2, 6). */
data class TrashDates(
    val deletedAt: Instant,
    val purgeAt: Instant,
)

/** An image in the trash (CORE-TRASH-2). */
data class TrashedImage(
    val image: ImageItem,
    val dates: TrashDates,
)

/**
 * A collection in the trash, with the number of images in it that are not in the trash themselves and the newest of
 * them for its cover (CORE-TRASH-2).
 */
data class TrashedCollection(
    val id: UUID,
    val name: String,
    val imageCount: Long,
    val newestImages: List<ImageItem>,
    val dates: TrashDates,
    /** It was hidden and comes back hidden (CORE-HID-6). */
    val hidden: Boolean = false,
    /** Images that went to the trash with it and are still there (CORE-HID-6). */
    val imagesTrashedWithIt: Long = 0,
)

/** How many of the user's images and collections are in the trash. */
data class TrashCounts(
    val images: Long,
    val collections: Long,
)

/** Images deleted for good in one batch, with their stored files, to be released afterwards (CORE-TRASH-4, 5). */
data class DeletedImages(
    val count: Int,
    val files: Set<UUID>,
)
