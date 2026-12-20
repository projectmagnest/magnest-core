package io.projectmagnest.core.storage.domain

import io.projectmagnest.core.storage.api.StoredFileId
import java.time.Instant

/**
 * A row of `storage.stored_file`: a file stored once, possibly used by several items.
 *
 * @property storageKey path of the file inside the media folder, see [StorageKeys]
 * @property claimedAt when the file was last saved or reused; unused files are removed only a day after it
 */
data class StoredFile(
    val id: StoredFileId,
    val storageKey: String,
    val sha256: String,
    val uploadSha256: String,
    val size: Long,
    val mimeType: String,
    val createdAt: Instant,
    val claimedAt: Instant,
)
