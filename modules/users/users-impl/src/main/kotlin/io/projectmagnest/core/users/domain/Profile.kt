package io.projectmagnest.core.users.domain

import io.projectmagnest.core.common.error.RuleViolationException

/** The signed-in user's own account details (CORE-USER-11). The username cannot be changed in the MVP. */
data class Profile(
    val username: String,
    val displayName: String,
    val email: String?,
    val imageSaveMode: ImageSaveMode = ImageSaveMode.ORIGINAL,
)

/** How the save popup saves images next time: the user's last choice (CORE-IMG-3), stored in lowercase. */
enum class ImageSaveMode {
    ORIGINAL,
    COMPRESSED,
    ;

    val stored: String get() = name.lowercase()

    companion object {
        fun ofStored(value: String): ImageSaveMode = entries.first { it.stored == value }
    }
}

/** The password typed to confirm a change is not the account's password (CORE-USER-11). */
class WrongPasswordException : RuleViolationException("users.wrong-password", "The password is not right.")
