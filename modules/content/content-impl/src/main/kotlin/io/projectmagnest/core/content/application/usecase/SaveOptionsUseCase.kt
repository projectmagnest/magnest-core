package io.projectmagnest.core.content.application.usecase

import io.projectmagnest.core.content.application.port.SaveSettingsSource
import io.projectmagnest.core.content.domain.SaveSettings
import io.projectmagnest.core.storage.api.ImageUploads
import io.projectmagnest.core.storage.api.UploadLimits
import java.util.UUID

/**
 * Everything a save popup needs in one answer (CORE-IMG-3, 4, 11, 12, 14, 16): the web app, the browser extension
 * and later the Android app open their popups with it.
 */
class SaveOptionsUseCase(
    private val uploads: ImageUploads,
    private val settings: SaveSettingsSource,
    private val room: RoomForImagesUseCase,
) {
    fun execute(
        owner: UUID,
        admin: Boolean,
    ): SaveOptionsResult = SaveOptionsResult(uploads.limits(), settings.of(owner), room.execute(admin))
}

/** [settings]`.alwaysCompress` means no original may be saved: the popup has no switch. */
data class SaveOptionsResult(
    val limits: UploadLimits,
    val settings: SaveSettings,
    val room: RoomForImagesResult,
)
