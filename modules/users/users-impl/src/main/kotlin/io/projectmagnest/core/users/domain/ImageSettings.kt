package io.projectmagnest.core.users.domain

import io.projectmagnest.core.common.error.RuleViolationException

/**
 * How compressed images are made (CORE-IMG-14, 15): one of the offered longest sides and qualities. Larger sizes are
 * not offered, because the files would hardly be smaller than originals.
 */
@ConsistentCopyVisibility
data class ImageSettings private constructor(
    val maxSide: Int,
    val quality: Int,
) {
    companion object {
        val SIDES: List<Int> = listOf(1024, 1080, 1280)
        val QUALITIES: List<Int> = listOf(90, 95, 100)

        /** The PRD's default for users and for new accounts: 1024 px, 95 %. */
        val DEFAULT = ImageSettings(1024, 95)

        fun of(
            maxSide: Int,
            quality: Int,
        ): ImageSettings {
            if (maxSide !in SIDES || quality !in QUALITIES) throw ImageSettingsInvalidException()
            return ImageSettings(maxSide, quality)
        }
    }
}

/** The settings admins change in Admin › Images (CORE-IMG-15, 16). */
data class ServerImageSettings(
    val defaults: ImageSettings,
    val alwaysCompress: Boolean,
)

/** A user's settings together with the server's switch, for Settings › Images (CORE-IMG-14, 16). */
data class UserImageSettings(
    val settings: ImageSettings,
    val alwaysCompress: Boolean,
)

class ImageSettingsInvalidException :
    RuleViolationException("users.image-settings-invalid", "This size or quality is not offered.")
