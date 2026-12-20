package io.projectmagnest.core.storage.application.port

import io.projectmagnest.core.storage.domain.TemporaryUpload
import io.projectmagnest.core.storage.domain.UploadTooLargeException
import java.io.InputStream
import java.nio.file.Path
import java.time.Instant
import java.util.UUID

/** Uploads waiting for a decision, and the work files made from them, on the same disk as the media files. */
interface UploadArea {
    /**
     * Copies [input] to its end into a new temporary upload, computing its SHA-256 on the way. Bytes beyond
     * [maxBytes] are read but not written, so that the client still gets the answer; then [UploadTooLargeException].
     */
    fun receive(
        input: InputStream,
        maxBytes: Long,
    ): TemporaryUpload

    /** The temporary upload, or `null` when it is gone. */
    fun upload(token: UUID): Path?

    /** A new empty work file next to the temporary upload (for a compressed version or a preview). */
    fun workFile(
        token: UUID,
        name: String,
    ): Path

    /** SHA-256 (lowercase hex) of a file. */
    fun sha256(file: Path): String

    /** Removes the temporary upload and its work files. */
    fun deleteUpload(token: UUID)

    /** Removes temporary uploads not touched since [before] (left behind by a crash or an aborted request). */
    fun deleteUploadsOlderThan(before: Instant): Int
}
