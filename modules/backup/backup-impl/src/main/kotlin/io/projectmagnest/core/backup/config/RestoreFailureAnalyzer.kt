package io.projectmagnest.core.backup.config

import io.projectmagnest.core.backup.domain.RestoreRefusedException
import io.projectmagnest.core.backup.domain.RestoreRefusedException.Reason
import org.springframework.boot.diagnostics.AbstractFailureAnalyzer
import org.springframework.boot.diagnostics.FailureAnalysis

/** Tells the admin in the log why the copy before the update was not put back, and what to do (CORE-UPD-6). */
class RestoreFailureAnalyzer : AbstractFailureAnalyzer<RestoreRefusedException>() {
    public override fun analyze(
        rootFailure: Throwable,
        cause: RestoreRefusedException,
    ): FailureAnalysis =
        FailureAnalysis(
            "The updater asked Magnest to go back to the copy made before the update (${cause.copyId}), but it " +
                "could not: ${cause.message}${cause.cause?.message?.let { " $it" } ?: ""}",
            when (cause.reason) {
                Reason.OTHER_VERSION -> {
                    "Start the version that made the copy: set MAGNEST_VERSION to the version at the end of " +
                        "${cause.copyId} in .env, then run docker compose up -d."
                }

                Reason.RESTORE_FAILED -> {
                    "Nothing was changed in the database. Check the reason above and the free space, then start " +
                        "again: docker compose up -d."
                }

                Reason.COPY_MISSING, Reason.COPY_DAMAGED -> {
                    "Start the new version again instead (set its MAGNEST_VERSION in .env), or remove " +
                        "restore-request.json from the magnest-backups volume to start this version on the database " +
                        "as it is now. See the copies with: docker compose exec magnest ls /var/lib/magnest/backups/before-update"
                }
            },
            cause,
        )
}
