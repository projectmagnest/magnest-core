package io.projectmagnest.core.setup.config

import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.projectmagnest.core.setup.domain.InvalidSecretKeyException
import io.projectmagnest.core.setup.domain.SecretKeyMismatchException
import io.projectmagnest.core.setup.domain.SecretKeyMissingException
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import java.util.UUID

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

    @Test
    fun `explains how to restore a missing key file, and what to do if it is lost for good`() {
        val cause = SecretKeyMissingException("/var/lib/magnest/data/secret.key", UUID.randomUUID())

        val analysis = SecretKeyFailureAnalyzer().analyze(RuntimeException(cause), cause)

        analysis.description shouldContain "/var/lib/magnest/data/secret.key is missing"
        analysis.description shouldContain "does not create a new key"
        analysis.action shouldContain "MAGNEST_DATA_DIR"
        analysis.action shouldContain "backup"
        analysis.action shouldContain "MAGNEST_REPLACE_LOST_SECRET_KEY=true"
        analysis.action!!.lines().none { it.startsWith(" ") } shouldBe true
    }

    @Test
    fun `explains that key file and database must come from the same server`() {
        val cause = SecretKeyMismatchException("/data/secret.key", UUID.randomUUID())

        val analysis = SecretKeyFailureAnalyzer().analyze(RuntimeException(cause), cause)

        analysis.description shouldContain "does not belong to installation"
        analysis.action shouldContain "same server and the same backup"
        analysis.action shouldContain "MAGNEST_REPLACE_LOST_SECRET_KEY=true"
    }
}
