package io.projectmagnest.core.content.application.port

import io.projectmagnest.core.content.domain.TrashDates
import java.time.Instant
import java.util.UUID

/** Hiding collections from the library (CORE-HID-1, 2, 6), on `content.collection.hidden_at`. */
interface CollectionVisibility {
    /**
     * Marks the owner's collection outside the trash as hidden since [hiddenAt], or shown when `null`. Answers
     * `null` if there is no such collection, else whether it was hidden before.
     */
    fun setHidden(
        owner: UUID,
        id: UUID,
        hiddenAt: Instant?,
    ): Boolean?

    /**
     * Images of the collection, not in the trash, that no other collection shows: those that leave the library when
     * it is hidden, or come back when it is shown.
     */
    fun countShownOnlyBy(collectionId: UUID): Long

    /** Images of the collection, not in the trash, that are in no other collection outside the trash. */
    fun countOnlyIn(collectionId: UUID): Long

    /** Moves the images of [countOnlyIn] to the trash with the collection's [dates]. */
    fun trashImagesOnlyIn(
        owner: UUID,
        collectionId: UUID,
        dates: TrashDates,
    )

    /**
     * Takes the images that went to the trash with the owner's collection (same moment) out of it again; the
     * collection must still be in the trash.
     */
    fun restoreImagesTrashedWith(
        owner: UUID,
        collectionId: UUID,
    )
}
