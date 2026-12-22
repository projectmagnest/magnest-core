package io.projectmagnest.core.storage.application.port

import io.projectmagnest.core.storage.api.StoredFileId
import io.projectmagnest.core.storage.domain.StoredFile
import java.time.Instant

/** Rows of `storage.stored_file`. */
interface StoredFileRepository {
    fun find(id: StoredFileId): StoredFile?

    fun findBySha256(sha256: String): StoredFile?

    /** Files whose `sha256` or `upload_sha256` equals [sha256]. */
    fun findByFingerprint(sha256: String): Set<StoredFileId>

    /** Inserts the row; `false` if a file with the same `sha256` exists already (saved at the same moment). */
    fun insert(file: StoredFile): Boolean

    /** Marks a reused file as just saved, so that the removal of unused files leaves it alone for a day. */
    fun claim(
        id: StoredFileId,
        at: Instant,
    )

    /** Up to [limit] files claimed before [before], ordered by id, after [after]. */
    fun claimedBefore(
        before: Instant,
        after: StoredFileId?,
        limit: Int,
    ): List<StoredFileId>

    /** Deletes the row if it is still not claimed since [before]; `false` if it was claimed again meanwhile. */
    fun deleteIfClaimedBefore(
        id: StoredFileId,
        before: Instant,
    ): Boolean

    /** Which of [ids] have a row. */
    fun existing(ids: Collection<StoredFileId>): Set<StoredFileId>

    /** Which of [ids] have a row whose `sha256` differs from its `upload_sha256`. */
    fun compressed(ids: Collection<StoredFileId>): Set<StoredFileId>
}
