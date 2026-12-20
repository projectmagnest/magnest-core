package io.projectmagnest.core.setup.config

import io.projectmagnest.core.setup.domain.InvalidSecretKeyException
import io.projectmagnest.core.setup.domain.SecretKeyMismatchException
import io.projectmagnest.core.setup.domain.SecretKeyMissingException
import org.springframework.boot.diagnostics.AbstractFailureAnalyzer
import org.springframework.boot.diagnostics.FailureAnalysis

/** Explains in the log what to do when the secret key file cannot be used (CORE-START-1). */
class SecretKeyFailureAnalyzer : AbstractFailureAnalyzer<InvalidSecretKeyException>() {
    public override fun analyze(
        rootFailure: Throwable,
        cause: InvalidSecretKeyException,
    ): FailureAnalysis =
        when (cause) {
            is SecretKeyMissingException -> {
                FailureAnalysis(
                    "${cause.message} Magnest does not create a new key, because data encrypted with the old one " +
                        "(such as authenticator app secrets) would become unreadable.",
                    """
                    Check that MAGNEST_DATA_DIR (in Docker: the magnest-data volume) is the data folder this server
                    used before, then restore the file from the system backup if it is gone.
                    """.trimIndent() + "\n" + LOST_FOR_GOOD +
                        "\nTo start over with an empty server, remove the database as well as the data folder.",
                    cause,
                )
            }

            is SecretKeyMismatchException -> {
                FailureAnalysis(
                    "${cause.message} With this key, data encrypted by this server (such as authenticator app " +
                        "secrets) cannot be read.",
                    """
                    The data folder (MAGNEST_DATA_DIR, in Docker the magnest-data volume) and the database must come
                    from the same server and the same backup. Restore the matching secret key file.
                    """.trimIndent() + "\n" + LOST_FOR_GOOD,
                    cause,
                )
            }

            else -> {
                FailureAnalysis(
                    "${cause.message} Magnest does not create a new key, because data encrypted with the old one " +
                        "would become unreadable.",
                    """
                    Make sure the data folder (MAGNEST_DATA_DIR, in Docker the magnest-data volume) belongs to the user
                    that runs Magnest. If the file was damaged, restore it from the system backup. Delete it only on a
                    new server that holds no data yet; Magnest then creates a new key on the next start.
                    """.trimIndent(),
                    cause,
                )
            }
        }

    private companion object {
        val LOST_FOR_GOOD =
            """
            If the old key is lost for good, start once with MAGNEST_REPLACE_LOST_SECRET_KEY=true, then remove the
            setting: users with an authenticator app sign in with a recovery code, or an admin turns off their second
            factor.
            """.trimIndent()
    }
}
