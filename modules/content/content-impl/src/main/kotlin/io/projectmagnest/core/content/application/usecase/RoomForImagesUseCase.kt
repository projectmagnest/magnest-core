package io.projectmagnest.core.content.application.usecase

import io.projectmagnest.core.storage.api.DiskSpace
import io.projectmagnest.core.storage.api.DiskState

/**
 * Whether there is room for new images, for the warning on every page (CORE-IMG-11, 12). Every signed-in user learns
 * the state; only admins how much is left, because only they can act on it.
 */
class RoomForImagesUseCase(
    private val disk: DiskSpace,
) {
    fun execute(admin: Boolean): RoomForImagesResult {
        val status = disk.status()
        return if (admin) {
            RoomForImagesResult(status.state, status.freeBytes, status.totalBytes)
        } else {
            RoomForImagesResult(status.state, null, null)
        }
    }
}

/** [freeBytes] and [totalBytes] are `null` for users who are not admins. */
data class RoomForImagesResult(
    val state: DiskState,
    val freeBytes: Long?,
    val totalBytes: Long?,
)
