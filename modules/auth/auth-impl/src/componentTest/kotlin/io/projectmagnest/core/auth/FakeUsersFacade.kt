package io.projectmagnest.core.auth

import io.projectmagnest.core.users.api.NewAccount
import io.projectmagnest.core.users.api.Role
import io.projectmagnest.core.users.api.UserId
import io.projectmagnest.core.users.api.UserSummary
import io.projectmagnest.core.users.api.UsersFacade
import org.springframework.stereotype.Component
import java.util.concurrent.ConcurrentHashMap

/** The users context is not on the classpath of auth's component tests; tests put users in here. */
@Component
class FakeUsersFacade : UsersFacade {
    val activeUsers = ConcurrentHashMap<UserId, UserSummary>()

    /** Lower-case login (username or email) → user and password. */
    val logins = ConcurrentHashMap<String, Pair<UserSummary, String>>()

    /** Adds an active user who can sign in with any of [logins] and [password]. */
    fun addUser(
        user: UserSummary,
        password: String,
        vararg logins: String,
    ) {
        activeUsers[user.id] = user
        logins.forEach { this.logins[it.lowercase()] = user to password }
    }

    override fun createFirstAdmin(account: NewAccount): UserSummary = throw UnsupportedOperationException()

    override fun findActiveUser(id: UserId): UserSummary? = activeUsers[id]

    override fun findActiveUserByUsername(username: String): UserSummary? =
        activeUsers.values.firstOrNull { it.username.equals(username.trim(), ignoreCase = true) }

    override fun listActiveAdmins(): List<UserSummary> = activeUsers.values.filter { Role.ADMIN in it.roles }

    override fun findAccountId(login: String): UserId? = logins[login.trim().lowercase()]?.first?.id

    override fun checkPassword(
        login: String,
        password: String,
    ): UserSummary? {
        val (user, right) = logins[login.trim().lowercase()] ?: return null
        return user.takeIf { password == right && activeUsers.containsKey(user.id) }
    }

    override fun verifyPassword(
        id: UserId,
        password: String,
    ): Boolean =
        activeUsers.containsKey(id) && logins.values.any { (user, right) -> user.id == id && right == password }

    override fun changePassword(
        id: UserId,
        newPassword: String,
    ) {
        logins.replaceAll { _, entry -> if (entry.first.id == id) entry.first to newPassword else entry }
    }

    /** Last use per user, as recorded by auth. */
    val lastUse = java.util.concurrent.ConcurrentHashMap<UserId, java.time.Instant>()

    override fun imageSaveSettings(id: UserId): io.projectmagnest.core.users.api.ImageSaveSettings? = null

    override fun recordUse(
        id: UserId,
        at: java.time.Instant,
    ) {
        lastUse.merge(id, at) { old, new -> maxOf(old, new) }
    }
}
