package io.projectmagnest.core.users.adapter.inbound.facade

import io.projectmagnest.core.users.api.ImageSaveSettings
import io.projectmagnest.core.users.api.NewAccount
import io.projectmagnest.core.users.api.UserId
import io.projectmagnest.core.users.api.UserSummary
import io.projectmagnest.core.users.api.UsersFacade
import io.projectmagnest.core.users.application.usecase.CheckPasswordQuery
import io.projectmagnest.core.users.application.usecase.CheckPasswordUseCase
import io.projectmagnest.core.users.application.usecase.CreateFirstAdminUseCase
import io.projectmagnest.core.users.application.usecase.FindActiveUserUseCase
import io.projectmagnest.core.users.application.usecase.ImageSettingsUseCase
import io.projectmagnest.core.users.application.usecase.SetPasswordUseCase
import io.projectmagnest.core.users.application.usecase.UserAdministrationUseCase
import org.springframework.stereotype.Component
import java.time.Instant

/** Implements the users context's public facade for other contexts. */
@Component
class UsersFacadeAdapter(
    private val createFirstAdmin: CreateFirstAdminUseCase,
    private val findActiveUser: FindActiveUserUseCase,
    private val checkPassword: CheckPasswordUseCase,
    private val setPassword: SetPasswordUseCase,
    private val administration: UserAdministrationUseCase,
    private val imageSettings: ImageSettingsUseCase,
) : UsersFacade {
    override fun imageSaveSettings(id: UserId): ImageSaveSettings? = imageSettings.forSaving(id)

    override fun createFirstAdmin(account: NewAccount): UserSummary = createFirstAdmin.execute(account).toSummary()

    override fun findActiveUser(id: UserId): UserSummary? = findActiveUser.execute(id)?.toSummary()

    override fun findActiveUserByUsername(username: String): UserSummary? =
        findActiveUser.byUsername(username)?.toSummary()

    override fun listActiveAdmins(): List<UserSummary> = findActiveUser.admins().map { it.toSummary() }

    override fun findAccountId(login: String): UserId? = checkPassword.findAccountId(login)

    override fun checkPassword(
        login: String,
        password: String,
    ): UserSummary? = checkPassword.execute(CheckPasswordQuery(login, password))?.toSummary()

    override fun verifyPassword(
        id: UserId,
        password: String,
    ): Boolean = checkPassword.verify(id, password)

    override fun changePassword(
        id: UserId,
        newPassword: String,
    ) = setPassword.execute(id, newPassword)

    override fun recordUse(
        id: UserId,
        at: Instant,
    ) = administration.recordUse(id, at)
}
