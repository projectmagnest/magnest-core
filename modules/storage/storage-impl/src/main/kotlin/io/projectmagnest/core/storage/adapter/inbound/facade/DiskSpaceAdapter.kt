package io.projectmagnest.core.storage.adapter.inbound.facade

import io.projectmagnest.core.storage.api.DiskSpace
import io.projectmagnest.core.storage.api.DiskStatus
import io.projectmagnest.core.storage.application.usecase.DiskSpaceUseCase

/** storage-api [DiskSpace] for content's disk warning (CORE-IMG-11, 12). */
class DiskSpaceAdapter(
    private val diskSpace: DiskSpaceUseCase,
) : DiskSpace {
    override fun status(): DiskStatus = diskSpace.status()
}
