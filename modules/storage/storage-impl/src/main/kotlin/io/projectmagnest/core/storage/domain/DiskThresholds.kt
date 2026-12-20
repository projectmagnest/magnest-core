package io.projectmagnest.core.storage.domain

import io.projectmagnest.core.storage.api.DiskState
import io.projectmagnest.core.storage.api.DiskStatus

/** Free and total bytes of one disk. */
data class DiskReading(
    val freeBytes: Long,
    val totalBytes: Long,
)

/**
 * When a disk counts as low or full (CORE-IMG-11, 12): low below [lowBytes] or [lowPercent] of the disk, whichever is
 * smaller; full below [fullBytes].
 */
data class DiskThresholds(
    val lowBytes: Long,
    val lowPercent: Int,
    val fullBytes: Long,
) {
    init {
        require(lowPercent in 0..PERCENT) { "lowPercent must be between 0 and 100" }
    }

    fun stateOf(disk: DiskReading): DiskState =
        when {
            disk.freeBytes < fullBytes -> DiskState.FULL
            disk.freeBytes < minOf(lowBytes, disk.totalBytes / PERCENT * lowPercent) -> DiskState.LOW
            else -> DiskState.OK
        }

    /** The disk with the least room decides: the worst state, then the least free space. */
    fun statusOf(disks: List<DiskReading>): DiskStatus {
        val worst =
            disks.maxWithOrNull(compareBy<DiskReading> { stateOf(it).ordinal }.thenByDescending { it.freeBytes })
                ?: error("No disk to measure")
        return DiskStatus(stateOf(worst), worst.freeBytes, worst.totalBytes)
    }

    private companion object {
        const val PERCENT = 100
    }
}
