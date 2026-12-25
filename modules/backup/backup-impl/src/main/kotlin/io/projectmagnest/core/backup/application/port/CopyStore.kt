package io.projectmagnest.core.backup.application.port

import io.projectmagnest.core.backup.domain.CopyFile
import io.projectmagnest.core.backup.domain.CopyId
import io.projectmagnest.core.backup.domain.CopyManifest
import io.projectmagnest.core.backup.domain.RestoreRequest
import java.io.InputStream
import java.io.OutputStream

/** Where the copies before an update are kept: the `magnest-backups` volume. */
interface CopyStore {
    fun freeBytes(): Long

    /** The complete copies (with a manifest), newest first. */
    fun complete(): List<CopyManifest>

    fun manifest(id: CopyId): CopyManifest?

    /** Starts a new copy; it becomes visible only with [NewCopy.commit]. */
    fun begin(id: CopyId): NewCopy

    fun remove(id: CopyId)

    /** Removes what copies cut short (power loss, full disk) left behind. */
    fun removeUnfinished()

    /** True when every file of [manifest] has its recorded size and checksum. */
    fun isIntact(manifest: CopyManifest): Boolean

    fun open(
        id: CopyId,
        file: String,
    ): InputStream

    fun restoreRequest(): RestoreRequest?

    fun removeRestoreRequest()
}

/** A copy being written. Closing it without [commit] removes it. */
interface NewCopy : AutoCloseable {
    fun write(
        name: String,
        content: (OutputStream) -> Unit,
    ): CopyFile

    fun commit(manifest: CopyManifest)
}
