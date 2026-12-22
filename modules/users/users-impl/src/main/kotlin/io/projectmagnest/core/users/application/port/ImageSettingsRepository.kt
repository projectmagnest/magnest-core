package io.projectmagnest.core.users.application.port

import io.projectmagnest.core.users.api.UserId
import io.projectmagnest.core.users.domain.ImageSaveMode
import io.projectmagnest.core.users.domain.ImageSettings
import io.projectmagnest.core.users.domain.ServerImageSettings

/** The user's and the server's settings for images (`users.app_user`, `users.server_setting`). */
interface ImageSettingsRepository {
    /** The settings and the last save choice of the active user [id]; `null` if disabled, deleted or unknown. */
    fun find(id: UserId): Pair<ImageSettings, ImageSaveMode>?

    fun update(
        id: UserId,
        settings: ImageSettings,
    )

    fun server(): ServerImageSettings

    fun updateServer(settings: ServerImageSettings)
}
