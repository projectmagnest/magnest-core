package io.projectmagnest.core.content.adapter.inbound.facade

import io.projectmagnest.core.content.application.usecase.FileUsageUseCase
import io.projectmagnest.core.storage.api.FileUsage
import io.projectmagnest.core.storage.api.StoredFileId

/** Tells storage which stored files items still point to, so that it removes only the others. */
class ContentFileUsage(
    private val usage: FileUsageUseCase,
) : FileUsage {
    override fun inUse(ids: Collection<StoredFileId>): Set<StoredFileId> =
        usage.inUse(ids.map { it.value }.toSet()).map(::StoredFileId).toSet()
}
