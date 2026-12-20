package io.projectmagnest.core.users.domain

import io.projectmagnest.core.users.api.UserId

/** What signing in needs to know about an account. Only the persistence adapter and the password check see it. */
data class StoredCredentials(
    val userId: UserId,
    val passwordHash: String,
    val active: Boolean,
) {
    override fun toString(): String = "StoredCredentials(userId=$userId, active=$active)"
}
