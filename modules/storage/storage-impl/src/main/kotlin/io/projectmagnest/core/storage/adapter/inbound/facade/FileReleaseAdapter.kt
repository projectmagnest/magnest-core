package io.projectmagnest.core.storage.adapter.inbound.facade

import io.projectmagnest.core.storage.api.FileRelease
import io.projectmagnest.core.storage.api.StoredFileId
import io.projectmagnest.core.storage.application.usecase.CleanUpStorageUseCase

/** [FileRelease] for other contexts. */
class FileReleaseAdapter(
    private val cleanUp: CleanUpStorageUseCase,
) : FileRelease {
    override fun releaseIfUnused(ids: Collection<StoredFileId>): Int = cleanUp.releaseIfUnused(ids)
}
