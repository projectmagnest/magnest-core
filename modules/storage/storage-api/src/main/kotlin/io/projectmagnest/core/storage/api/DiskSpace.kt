package io.projectmagnest.core.storage.api

/**
 * Free disk space for saving (CORE-IMG-11, 12): the disk of the media files and, when the server can see it, the
 * database's disk.
 */
fun interface DiskSpace {
    /** Measured now, on the disk with the least room. */
    fun status(): DiskStatus
}

/**
 * How much room there is.
 *
 * @property state what users see: [DiskState.LOW] warns, [DiskState.FULL] stops saving
 * @property freeBytes free on the disk with the least room (for admins)
 * @property totalBytes size of that disk
 */
data class DiskStatus(
    val state: DiskState,
    val freeBytes: Long,
    val totalBytes: Long,
)

enum class DiskState {
    OK,

    /** Less than 10 GB or 10 % free, whichever is smaller (CORE-IMG-11). */
    LOW,

    /** Less than 1 GB free: new images are refused with [DiskFullException] (CORE-IMG-12). */
    FULL,
}
