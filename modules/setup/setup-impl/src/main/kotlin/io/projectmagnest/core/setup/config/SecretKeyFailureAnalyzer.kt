package io.projectmagnest.core.setup.config

import io.projectmagnest.core.setup.domain.InvalidSecretKeyException
import org.springframework.boot.diagnostics.AbstractFailureAnalyzer
import org.springframework.boot.diagnostics.FailureAnalysis

/** Explains in the log what to do when the secret key file cannot be used (CORE-START-1). */
class SecretKeyFailureAnalyzer : AbstractFailureAnalyzer<InvalidSecretKeyException>() {
    public override fun analyze(
        rootFailure: Throwable,
        cause: InvalidSecretKeyException,
    ): FailureAnalysis =
        FailureAnalysis(
            "${cause.message} Magnest does not create a new key, because data encrypted with the old one would " +
                "become unreadable.",
            """
            Make sure the data folder (MAGNEST_DATA_DIR, in Docker the magnest-data volume) belongs to the user that
            runs Magnest. If the file was damaged, restore it from the system backup. Delete it only on a new server
            that holds no data yet; Magnest then creates a new key on the next start.
            """.trimIndent(),
            cause,
        )
}
