package io.projectmagnest.core.users.application.usecase

import io.projectmagnest.core.users.api.PasswordConfirmation
import io.projectmagnest.core.users.api.UserId
import io.projectmagnest.core.users.application.port.ProfileRepository
import io.projectmagnest.core.users.domain.AccountTakenException
import io.projectmagnest.core.users.domain.DisplayName
import io.projectmagnest.core.users.domain.EmailAddress
import io.projectmagnest.core.users.domain.ImageSaveMode
import io.projectmagnest.core.users.domain.Profile
import io.projectmagnest.core.users.domain.UserNotFoundException
import io.projectmagnest.core.users.domain.WrongPasswordException
import org.springframework.transaction.annotation.Transactional

/**
 * A user edits their own profile (CORE-USER-11): the display name at any time; adding, changing or removing the
 * email address only with the password; the save popup's last choice (CORE-IMG-3). The username cannot be changed.
 */
open class ProfileUseCase(
    private val profiles: ProfileRepository,
    private val passwords: PasswordConfirmation,
) {
    @Transactional(readOnly = true)
    open fun get(user: UserId): Profile = profiles.find(user) ?: throw UserNotFoundException()

    @Transactional
    open fun changeDisplayName(
        user: UserId,
        displayName: String,
    ): Profile {
        get(user)
        profiles.updateDisplayName(user, DisplayName.of(displayName))
        return get(user)
    }

    /** Remembers the save popup's choice for next time (CORE-IMG-3). */
    @Transactional
    open fun changeImageSaveMode(
        user: UserId,
        mode: ImageSaveMode,
    ): Profile {
        get(user)
        profiles.updateImageSaveMode(user, mode)
        return get(user)
    }

    /**
     * [email] `null` or blank removes it. The address is checked first, then the password (a wrong one is counted and
     * kept: no rollback), and only then whether another account has it, so nobody learns that without the password.
     */
    @Transactional(noRollbackFor = [WrongPasswordException::class])
    open fun changeEmail(
        user: UserId,
        email: String?,
        password: String,
        clientAddress: String,
    ): Profile {
        get(user)
        val address = EmailAddress.ofOptional(email)
        if (!passwords.confirm(user, password, clientAddress)) throw WrongPasswordException()
        if (address != null && profiles.emailInUseByOther(user, address)) {
            throw AccountTakenException.emailTaken()
        }
        profiles.updateEmail(user, address)
        return get(user)
    }
}
