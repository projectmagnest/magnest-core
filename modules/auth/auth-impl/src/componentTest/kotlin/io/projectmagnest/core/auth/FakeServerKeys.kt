package io.projectmagnest.core.auth

import io.projectmagnest.core.auth.api.ServerKeys
import org.springframework.stereotype.Component
import java.security.MessageDigest

/** The setup context, which owns the secret key file, is not on the classpath; a fixed test key stands in. */
@Component
class FakeServerKeys : ServerKeys {
    override fun derive(purpose: String): ByteArray =
        MessageDigest.getInstance("SHA-256").digest("component-test-key:$purpose".toByteArray())
}
