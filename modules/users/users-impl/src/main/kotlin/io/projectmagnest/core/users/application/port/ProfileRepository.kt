package io.projectmagnest.core.users.application.port

import io.projectmagnest.core.users.api.UserId
import io.projectmagnest.core.users.domain.DisplayName
import io.projectmagnest.core.users.domain.EmailAddress
import io.projectmagnest.core.users.domain.ImageSaveMode
import io.projectmagnest.core.users.domain.Profile

/** The details a user changes themselves (CORE-USER-11). */
interface ProfileRepository {
    /** The profile of the active user [id]; `null` if the account is disabled, deleted or unknown. */
    fun find(id: UserId): Profile?

    fun updateDisplayName(
        id: UserId,
        displayName: DisplayName,
    )

    fun updateImageSaveMode(
        id: UserId,
        mode: ImageSaveMode,
    )

    /** Whether an account other than [id] has [email], ignoring case; deleted accounts in their 30 days included. */
    fun emailInUseByOther(
        id: UserId,
        email: EmailAddress,
    ): Boolean

    /** Sets or removes the email address. Throws `users.email-taken` if another account took it meanwhile. */
    fun updateEmail(
        id: UserId,
        email: EmailAddress?,
    )
}
