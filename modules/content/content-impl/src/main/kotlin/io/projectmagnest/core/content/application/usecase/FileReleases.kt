package io.projectmagnest.core.content.application.usecase

import io.projectmagnest.core.storage.api.FileRelease
import io.projectmagnest.core.storage.api.StoredFileId
import org.slf4j.LoggerFactory
import java.util.UUID

private val log = LoggerFactory.getLogger(FileRelease::class.java)

/**
 * Releases the stored files of items that were just deleted for good (CORE-TRASH-4, 5): rows first, files
 * afterwards. A failure is only logged: the rows are gone already, and storage's daily clean-up removes the files.
 */
internal fun FileRelease.releaseQuietly(files: Set<UUID>) {
    if (files.isEmpty()) return
    runCatching { releaseIfUnused(files.map(::StoredFileId)) }
        .onFailure { log.warn("Could not release {} stored files now; the daily clean-up will", files.size, it) }
}
