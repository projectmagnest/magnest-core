package io.projectmagnest.core.content.application.port

import io.projectmagnest.core.content.domain.DeletedSection
import io.projectmagnest.core.content.domain.SectionName
import java.time.Instant
import java.util.UUID

/**
 * Deleting sections and putting them back ("Undo", CORE-SEC-8): what a deleted section was is kept in
 * `content.deleted_section` until it is put back or forgotten. Like [SectionRepository], only ever sections of
 * [collectionId], which the caller has checked.
 */
interface DeletedSectionRepository {
    /**
     * Deletes the section; its images stay in the collection, in no section. What it was is kept for "Undo"
     * (CORE-SEC-8). Answers how many of its images outside the trash are now in no section; `null` if there is no
     * such section.
     */
    fun delete(
        collectionId: UUID,
        id: UUID,
        now: Instant,
    ): Long?

    /** The section deleted after [after] that can still be put back; `null` otherwise. */
    fun deleted(
        collectionId: UUID,
        id: UUID,
        after: Instant,
    ): DeletedSection?

    /**
     * Puts the deleted section back under [name], with its images that are still in the collection and in no
     * section; forgets what was kept for "Undo". `false` if there is nothing deleted after [after] to put back.
     */
    fun restore(
        collectionId: UUID,
        id: UUID,
        name: SectionName,
        after: Instant,
    ): Boolean

    /** Forgets deleted sections that can no longer be put back; answers how many. */
    fun forgetDeletedUntil(time: Instant): Int
}
