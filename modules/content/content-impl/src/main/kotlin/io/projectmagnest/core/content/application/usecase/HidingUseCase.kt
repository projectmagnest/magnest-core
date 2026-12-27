package io.projectmagnest.core.content.application.usecase

import io.projectmagnest.core.content.application.port.CollectionRepository
import io.projectmagnest.core.content.application.port.CollectionVisibility
import io.projectmagnest.core.content.domain.CollectionNotFoundException
import io.projectmagnest.core.content.domain.CollectionTrashCheck
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.temporal.ChronoUnit
import java.util.UUID

/**
 * Hiding a collection from the library and showing it again (CORE-HID-1, 2), and the question before moving one to
 * the trash (CORE-HID-6). Which images are hidden is decided by the library's rule in the persistence adapter.
 */
open class HidingUseCase(
    private val collections: CollectionRepository,
    private val visibility: CollectionVisibility,
    private val clock: Clock,
) {
    /** Answers how many images left the library: 0 if the collection was hidden already. */
    @Transactional
    open fun hide(
        owner: UUID,
        id: UUID,
    ): Long = change(owner, id, hide = true)

    /** Answers how many images came back to the library: 0 if the collection was shown already. */
    @Transactional
    open fun show(
        owner: UUID,
        id: UUID,
    ): Long = change(owner, id, hide = false)

    @Transactional(readOnly = true)
    open fun trashCheck(
        owner: UUID,
        id: UUID,
    ): CollectionTrashCheck {
        val collection = collections.find(owner, id) ?: throw CollectionNotFoundException()
        return CollectionTrashCheck(collection.imageCount, visibility.countOnlyIn(id))
    }

    private fun change(
        owner: UUID,
        id: UUID,
        hide: Boolean,
    ): Long {
        val hiddenAt = if (hide) clock.instant().truncatedTo(ChronoUnit.MICROS) else null
        val wasHidden = visibility.setHidden(owner, id, hiddenAt) ?: throw CollectionNotFoundException()
        // The images no other shown collection holds are those that left (or came back): the same set either way.
        return if (wasHidden == hide) 0 else visibility.countShownOnlyBy(id)
    }
}
