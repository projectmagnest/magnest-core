package io.projectmagnest.core.content

import io.projectmagnest.core.users.api.ImageSaveSettings
import io.projectmagnest.core.users.api.NewAccount
import io.projectmagnest.core.users.api.UserId
import io.projectmagnest.core.users.api.UserSummary
import io.projectmagnest.core.users.api.UsersFacade
import org.springframework.stereotype.Component
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap

/**
 * The users context is not on the classpath of content's component tests: every user saves with [DEFAULT] unless a
 * test sets [settings] for them. Nothing else of users is asked by content.
 */
@Component
class FakeUsers : UsersFacade {
    val settings = ConcurrentHashMap<UserId, ImageSaveSettings>()

    override fun imageSaveSettings(id: UserId): ImageSaveSettings = settings[id] ?: DEFAULT

    fun clear() = settings.clear()

    override fun createFirstAdmin(account: NewAccount): UserSummary = unused()

    override fun findActiveUser(id: UserId): UserSummary? = unused()

    override fun findActiveUserByUsername(username: String): UserSummary? = unused()

    override fun listActiveAdmins(): List<UserSummary> = unused()

    override fun findAccountId(login: String): UserId? = unused()

    override fun checkPassword(
        login: String,
        password: String,
    ): UserSummary? = unused()

    override fun verifyPassword(
        id: UserId,
        password: String,
    ): Boolean = unused()

    override fun changePassword(
        id: UserId,
        newPassword: String,
    ) = unused()

    override fun recordUse(
        id: UserId,
        at: Instant,
    ) = unused()

    private fun unused(): Nothing = error("Content does not ask users for this")

    companion object {
        val DEFAULT =
            ImageSaveSettings(lastChoiceCompressed = true, maxSide = 1024, quality = 95, alwaysCompress = false)
    }
}
