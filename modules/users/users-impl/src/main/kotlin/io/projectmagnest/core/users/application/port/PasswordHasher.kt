package io.projectmagnest.core.users.application.port

import io.projectmagnest.core.users.domain.Password

/** Turns a password into an Argon2id hash. Passwords are never stored or logged as they are. */
fun interface PasswordHasher {
    fun hash(password: Password): String
}
