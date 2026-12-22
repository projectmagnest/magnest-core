package io.projectmagnest.core.setup

import io.projectmagnest.core.auth.api.AccessFacade
import io.projectmagnest.core.auth.api.SessionCookie
import io.projectmagnest.core.auth.api.WebSessionFacade
import io.projectmagnest.core.users.api.NewAccount
import io.projectmagnest.core.users.api.Role
import io.projectmagnest.core.users.api.UserId
import io.projectmagnest.core.users.api.UserSummary
import io.projectmagnest.core.users.api.UsersFacade
import org.springframework.stereotype.Component
import java.time.Duration
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList

/** The users context is not on the classpath of setup's component tests. */
@Component
class FakeUsersFacade : UsersFacade {
    val created = CopyOnWriteArrayList<NewAccount>()

    override fun createFirstAdmin(account: NewAccount): UserSummary {
        created += account
        return UserSummary(
            UserId(UUID.randomUUID()),
            account.username,
            account.displayName,
            setOf(Role.ADMIN, Role.MEMBER),
        )
    }

    override fun findActiveUser(id: UserId): UserSummary? = null

    override fun findAccountId(login: String): UserId? = null

    override fun checkPassword(
        login: String,
        password: String,
    ): UserSummary? = null

    override fun findActiveUserByUsername(username: String): UserSummary? = null

    override fun listActiveAdmins(): List<UserSummary> = emptyList()

    override fun verifyPassword(
        id: UserId,
        password: String,
    ): Boolean = false

    override fun changePassword(
        id: UserId,
        newPassword: String,
    ) = Unit

    override fun imageSaveSettings(id: UserId): io.projectmagnest.core.users.api.ImageSaveSettings? = null

    override fun recordUse(
        id: UserId,
        at: java.time.Instant,
    ) = Unit
}

/** The auth context is not on the classpath of setup's component tests. */
@Component
class FakeWebSessionFacade : WebSessionFacade {
    override fun startSession(
        userId: UserId,
        browser: String?,
        secure: Boolean,
    ): SessionCookie = SessionCookie("magnest_session", "fake-$userId", Duration.ofDays(30), secure)
}

/** The auth context is not on the classpath of setup's component tests. */
@Component
class FakeAccessFacade : AccessFacade {
    override fun signOutEverywhere(userId: UserId) = Unit

    override fun revokeAllAppTokens(): Int = 0
}
