package io.projectmagnest.core.users.application.port

import io.projectmagnest.core.users.domain.Password

/** Argon2id hashes of passwords. Passwords are never stored or logged as they are. */
interface PasswordHasher {
    fun hash(password: Password): String

    fun matches(
        password: String,
        hash: String,
    ): Boolean

    /**
     * Spends the same time as [matches] without a stored hash, for logins that do not exist, so the answer time does
     * not reveal which users exist (CORE-AUTH-1).
     */
    fun matchesNothing(password: String)
}
