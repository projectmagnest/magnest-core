package io.projectmagnest.core.auth

import io.projectmagnest.core.auth.api.HttpsRequirement
import org.springframework.stereotype.Component

/** The setup context, which knows the installation type, is not on the classpath; tests switch it here. */
@Component
class FakeHttpsRequirement : HttpsRequirement {
    @Volatile
    var required = false

    override fun requiresHttps(): Boolean = required
}
