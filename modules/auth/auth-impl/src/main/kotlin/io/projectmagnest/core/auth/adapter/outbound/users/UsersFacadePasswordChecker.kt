package io.projectmagnest.core.auth.adapter.outbound.users

import io.projectmagnest.core.auth.application.port.PasswordChecker
import io.projectmagnest.core.users.api.UserId
import io.projectmagnest.core.users.api.UserSummary
import io.projectmagnest.core.users.api.UsersFacade
import org.springframework.stereotype.Component
import java.util.UUID

/** Passwords belong to the users context; auth asks through its facade. */
@Component
class UsersFacadePasswordChecker(
    private val users: UsersFacade,
) : PasswordChecker {
    override fun findAccountId(login: String): UUID? = users.findAccountId(login)?.value

    override fun checkPassword(
        login: String,
        password: String,
    ): UserSummary? = users.checkPassword(login, password)

    override fun verifyPassword(
        userId: UUID,
        password: String,
    ): Boolean = users.verifyPassword(UserId(userId), password)

    override fun changePassword(
        userId: UUID,
        newPassword: String,
    ) = users.changePassword(UserId(userId), newPassword)
}
