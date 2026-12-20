package io.projectmagnest.core.users.adapter.outbound.crypto

import io.projectmagnest.core.users.application.port.PasswordHasher
import io.projectmagnest.core.users.domain.Password
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder
import org.springframework.stereotype.Component

/** Argon2id through Spring Security (BouncyCastle), with the parameters Spring Security recommends. */
@Component
class Argon2PasswordHasher : PasswordHasher {
    private val encoder = Argon2PasswordEncoder.defaultsForSpringSecurity_v5_8()

    /** A hash with the same parameters as real ones; no password matches it in practice. */
    private val unusedHash: String by lazy { encoder.encode(UNUSED_PASSWORD).orEmpty() }

    override fun hash(password: Password): String =
        checkNotNull(encoder.encode(password.value)) {
            "Argon2 returned no hash"
        }

    override fun matches(
        password: String,
        hash: String,
    ): Boolean = encoder.matches(password, hash)

    override fun matchesNothing(password: String) {
        encoder.matches(password, unusedHash)
    }

    private companion object {
        const val UNUSED_PASSWORD = "magnest-timing-only-not-a-password"
    }
}
