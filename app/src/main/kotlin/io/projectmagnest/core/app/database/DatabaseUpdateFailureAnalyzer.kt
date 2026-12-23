package io.projectmagnest.core.app.database

import org.springframework.boot.diagnostics.AbstractFailureAnalyzer
import org.springframework.boot.diagnostics.FailureAnalysis

/** Tells the admin in the log which version works with the database (CORE-REL-3). */
class DatabaseNewerThanServerFailureAnalyzer : AbstractFailureAnalyzer<DatabaseNewerThanServerException>() {
    public override fun analyze(
        rootFailure: Throwable,
        cause: DatabaseNewerThanServerException,
    ): FailureAnalysis =
        FailureAnalysis(
            "${cause.message} An older version cannot use it.",
            (
                cause.neededVersion?.let { "Start Magnest $it or newer: set MAGNEST_VERSION=$it in .env, then run " }
                    ?: "Start the newer version again: set its version as MAGNEST_VERSION in .env, then run "
            ) +
                "docker compose up -d.\n" +
                "Going back to an older version is safe only by restoring a backup made before the update.",
            cause,
        )
}

/** Tells the admin in the log that nothing was changed, and which version still works (CORE-REL-3). */
class DatabaseUpdateFailedFailureAnalyzer : AbstractFailureAnalyzer<DatabaseUpdateFailedException>() {
    public override fun analyze(
        rootFailure: Throwable,
        cause: DatabaseUpdateFailedException,
    ): FailureAnalysis =
        FailureAnalysis(
            "Magnest ${cause.serverVersion} could not update the database, so nothing was changed: all its database " +
                "updates run together or not at all. Reason: ${cause.cause?.message}",
            when {
                !cause.hadData -> {
                    "The database was new and stays empty. Check the log above, then start again."
                }

                cause.workingVersion != null -> {
                    "Magnest ${cause.workingVersion} still works with this database: set " +
                        "MAGNEST_VERSION=${cause.workingVersion} in .env and run docker compose up -d, then report " +
                        "the problem."
                }

                else -> {
                    "The version that ran before still works with this database: set it as MAGNEST_VERSION in .env " +
                        "and run docker compose up -d, then report the problem."
                }
            },
            cause,
        )
}
