package io.projectmagnest.core.setup.config

import io.projectmagnest.core.setup.domain.InvalidServerIdentityException
import io.projectmagnest.core.setup.domain.ServerIdentityMismatchException
import io.projectmagnest.core.setup.domain.ServerIdentityMissingException
import org.springframework.boot.diagnostics.AbstractFailureAnalyzer
import org.springframework.boot.diagnostics.FailureAnalysis

/** Explains in the log what to do when the identity key file cannot be used (EXT-CONN-4). */
class ServerIdentityFailureAnalyzer : AbstractFailureAnalyzer<InvalidServerIdentityException>() {
    public override fun analyze(
        rootFailure: Throwable,
        cause: InvalidServerIdentityException,
    ): FailureAnalysis =
        when (cause) {
            is ServerIdentityMissingException -> {
                FailureAnalysis(
                    "${cause.message} Magnest does not create a new identity, because every connected app and " +
                        "browser extension would stop trusting this server.",
                    """
                    Check that MAGNEST_DATA_DIR (in Docker: the magnest-data volume) is the data folder this server
                    used before, then restore identity.key from the system backup if it is gone.
                    """.trimIndent() + "\n" + LOST_FOR_GOOD,
                    cause,
                )
            }

            is ServerIdentityMismatchException -> {
                FailureAnalysis(
                    "${cause.message} Apps and extensions connected to this server would not recognize it.",
                    """
                    The data folder (MAGNEST_DATA_DIR, in Docker the magnest-data volume) and the database must come
                    from the same server and the same backup. Restore the matching identity.key.
                    """.trimIndent() + "\n" + LOST_FOR_GOOD,
                    cause,
                )
            }

            else -> {
                FailureAnalysis(
                    "${cause.message} Magnest does not create a new identity by itself.",
                    """
                    Make sure the data folder (MAGNEST_DATA_DIR, in Docker the magnest-data volume) belongs to the user
                    that runs Magnest. If the file was damaged, restore it from the system backup.
                    """.trimIndent() + "\n" + LOST_FOR_GOOD,
                    cause,
                )
            }
        }

    private companion object {
        val LOST_FOR_GOOD =
            """
            If the identity is lost for good, start once with MAGNEST_REPLACE_LOST_IDENTITY=true, then remove the
            setting: every app and browser extension is signed out and has to be connected again.
            """.trimIndent()
    }
}
