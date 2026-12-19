package io.projectmagnest.core.setup.config

import io.kotest.matchers.string.shouldContain
import io.projectmagnest.core.setup.domain.InvalidInstallationTypeException
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test

@Tag("CORE-START-2")
class InvalidInstallationTypeFailureAnalyzerTest {
    @Test
    fun `tells the admin which line to add`() {
        val cause = InvalidInstallationTypeException(null)

        val analysis = InvalidInstallationTypeFailureAnalyzer().analyze(RuntimeException(cause), cause)

        analysis.description shouldContain "not set"
        analysis.action shouldContain "MAGNEST_INSTALLATION_TYPE=home"
        analysis.action shouldContain "MAGNEST_INSTALLATION_TYPE=public"
    }
}
