package io.projectmagnest.core.setup.config

import io.projectmagnest.core.setup.domain.InvalidInstallationTypeException
import org.springframework.boot.diagnostics.AbstractFailureAnalyzer
import org.springframework.boot.diagnostics.FailureAnalysis

/** Explains in the log what to add when the installation type is missing or wrong (CORE-START-2). */
class InvalidInstallationTypeFailureAnalyzer : AbstractFailureAnalyzer<InvalidInstallationTypeException>() {
    public override fun analyze(
        rootFailure: Throwable,
        cause: InvalidInstallationTypeException,
    ): FailureAnalysis =
        FailureAnalysis(
            "${cause.message} Magnest needs to know whether it runs at home or on the public internet.",
            """
            Add one line to your settings file (.env next to compose.yaml), then start Magnest again:

                MAGNEST_INSTALLATION_TYPE=home      # reachable only from your home network or VPN
                MAGNEST_INSTALLATION_TYPE=public    # reachable from the internet, e.g. a VPS
            """.trimIndent(),
            cause,
        )
}
