package io.projectmagnest.core.users.adapter.outbound.crypto

import io.projectmagnest.core.users.application.port.PasswordHasher
import io.projectmagnest.core.users.domain.Password
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder
import org.springframework.stereotype.Component

/** Argon2id through Spring Security (BouncyCastle), with the parameters Spring Security recommends. */
@Component
class Argon2PasswordHasher : PasswordHasher {
    private val encoder = Argon2PasswordEncoder.defaultsForSpringSecurity_v5_8()

    override fun hash(password: Password): String =
        checkNotNull(encoder.encode(password.value)) {
            "Argon2 returned no hash"
        }

    /** For tests and, later, signing in (CORE-AUTH-1). */
    fun matches(
        password: String,
        hash: String,
    ): Boolean = encoder.matches(password, hash)
}
