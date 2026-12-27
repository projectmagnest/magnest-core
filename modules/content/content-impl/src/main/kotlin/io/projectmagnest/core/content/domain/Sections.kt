package io.projectmagnest.core.content.domain

import java.time.Duration
import java.time.Instant
import java.util.UUID

/**
 * A section of a collection as its card and page show it (CORE-SEC-1, 3).
 *
 * @property imageCount images in it that are not in the trash
 * @property newestImage the newest of them by the time it was added to the collection; `null` for an empty section
 */
data class Section(
    val id: UUID,
    val collectionId: UUID,
    val name: String,
    val createdAt: Instant,
    val imageCount: Long,
    val newestImage: ImageItem?,
)

/** The section an image is in, inside one collection (CORE-SEC-6). */
data class SectionRef(
    val id: UUID,
    val name: String,
)

/** Where an image goes inside its collection: into [sectionId], or into no section when it is `null` (CORE-SEC-5). */
data class SectionPlacement(
    val itemId: UUID,
    val sectionId: UUID?,
)

/** A deleted section that "Undo" can still put back (CORE-SEC-8). */
data class DeletedSection(
    val id: UUID,
    val name: String,
)

/** How long a deleted section can be put back (CORE-SEC-8); the hourly clean-up forgets older ones. */
object SectionUndo {
    val KEPT: Duration = Duration.ofHours(1)

    /** Deletions at or before this time can no longer be undone. */
    fun expiredAt(now: Instant): Instant = now.minus(KEPT)
}
