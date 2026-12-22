package io.projectmagnest.core.users.application.usecase

import io.projectmagnest.core.users.api.ImageSaveSettings
import io.projectmagnest.core.users.api.Role
import io.projectmagnest.core.users.api.UserId
import io.projectmagnest.core.users.application.port.ImageSettingsRepository
import io.projectmagnest.core.users.application.port.UserRepository
import io.projectmagnest.core.users.domain.AdminRequiredException
import io.projectmagnest.core.users.domain.ImageSaveMode
import io.projectmagnest.core.users.domain.ImageSettings
import io.projectmagnest.core.users.domain.ServerImageSettings
import io.projectmagnest.core.users.domain.UserImageSettings
import io.projectmagnest.core.users.domain.UserNotFoundException
import org.springframework.transaction.annotation.Transactional

/**
 * Settings › Images and Admin › Images (CORE-IMG-14, 15, 16). A user's settings change only images saved from then
 * on; the admin's size and quality are copied into accounts created from then on (by the account's insert), while
 * "Always compress images" applies to everyone at once.
 */
open class ImageSettingsUseCase(
    private val settings: ImageSettingsRepository,
    private val users: UserRepository,
) {
    @Transactional(readOnly = true)
    open fun get(user: UserId): UserImageSettings {
        val (own, _) = settings.find(user) ?: throw UserNotFoundException()
        return UserImageSettings(own, settings.server().alwaysCompress)
    }

    @Transactional
    open fun change(
        user: UserId,
        maxSide: Int,
        quality: Int,
    ): UserImageSettings {
        val chosen = ImageSettings.of(maxSide, quality)
        get(user)
        settings.update(user, chosen)
        return get(user)
    }

    /** For the context that saves images; `null` for an account that is not active. */
    @Transactional(readOnly = true)
    open fun forSaving(user: UserId): ImageSaveSettings? {
        val (own, mode) = settings.find(user) ?: return null
        return ImageSaveSettings(
            lastChoiceCompressed = mode == ImageSaveMode.COMPRESSED,
            maxSide = own.maxSide,
            quality = own.quality,
            alwaysCompress = settings.server().alwaysCompress,
        )
    }

    @Transactional(readOnly = true)
    open fun server(admin: UserId): ServerImageSettings {
        requireAdmin(admin)
        return settings.server()
    }

    @Transactional
    open fun changeServer(
        admin: UserId,
        defaultMaxSide: Int,
        defaultQuality: Int,
        alwaysCompress: Boolean,
    ): ServerImageSettings {
        val chosen = ServerImageSettings(ImageSettings.of(defaultMaxSide, defaultQuality), alwaysCompress)
        requireAdmin(admin)
        settings.updateServer(chosen)
        return settings.server()
    }

    /** Security lets only admins reach Admin › Images; the role may have been taken away in the same moment. */
    private fun requireAdmin(admin: UserId) {
        if (users.findActive(admin)?.roles?.contains(Role.ADMIN) != true) throw AdminRequiredException()
    }
}
