package io.projectmagnest.core.storage.application.usecase

import io.projectmagnest.core.storage.api.DiskFullException
import io.projectmagnest.core.storage.api.DiskState
import io.projectmagnest.core.storage.api.DiskStatus
import io.projectmagnest.core.storage.application.port.DiskProbe
import io.projectmagnest.core.storage.domain.DiskThresholds

/**
 * Free disk space (CORE-IMG-11, 12). Measured on every question: asking the operating system is cheap, and the
 * answer is then never older than the request.
 */
class DiskSpaceUseCase(
    private val probe: DiskProbe,
    private val thresholds: DiskThresholds,
) {
    fun status(): DiskStatus = thresholds.statusOf(probe.disks())

    /** Before an upload is read and again before it is written: no new images on a full disk. */
    fun requireRoom() {
        if (status().state == DiskState.FULL) throw DiskFullException()
    }
}
