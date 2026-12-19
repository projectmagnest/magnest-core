package io.projectmagnest.core.setup.config

import io.kotest.matchers.string.shouldContain
import io.projectmagnest.core.setup.domain.InvalidSecretKeyException
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test

@Tag("CORE-START-1")
class SecretKeyFailureAnalyzerTest {
    @Test
    fun `explains what to do with a broken key file`() {
        val cause = InvalidSecretKeyException("The secret key file does not contain a valid key.")

        val analysis = SecretKeyFailureAnalyzer().analyze(RuntimeException(cause), cause)

        analysis.description shouldContain "does not create a new key"
        analysis.action shouldContain "MAGNEST_DATA_DIR"
        analysis.action shouldContain "backup"
    }
}
