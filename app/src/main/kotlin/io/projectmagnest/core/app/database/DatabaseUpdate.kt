package io.projectmagnest.core.app.database

import io.projectmagnest.core.backup.api.RestoreBeforeStart
import org.flywaydb.core.Flyway
import org.flywaydb.core.api.FlywayException
import org.flywaydb.core.api.MigrationInfo
import org.flywaydb.core.api.MigrationState
import org.slf4j.LoggerFactory

/**
 * Updates the database on start (CORE-REL-3). Two rules on top of Flyway's own:
 * - An older server never starts on a database that a newer one has changed: applied migrations this build does not
 *   know stop the start, naming the version that applied them.
 * - All pending migrations run in one transaction ([DatabaseUpdateConfiguration] sets `group`), so a failure leaves
 *   the database as it was; the error names the version that last changed it, which still works with it.
 *
 * Which version applied a migration is read from Flyway's `installed_by` column, which every server fills with
 * `magnest <version>` (see [installedBy]). Rows from before that say only the database user.
 *
 * Before all this, a copy before an update is put back when the updater asked for it ([restore], CORE-UPD-6): it
 * has to come first, because the newer version may have changed the database. Admin commands skip it
 * ([restoreBeforeStart] false): they run next to a running server and never go back.
 */
class DatabaseUpdate(
    val serverVersion: String,
    private val restore: RestoreBeforeStart = RestoreBeforeStart { null },
    private val restoreBeforeStart: Boolean = true,
) {
    fun run(flyway: Flyway) {
        if (restoreBeforeStart) restore.restoreIfRequested()
        val info = flyway.info()
        val unknown = info.applied().filter { it.state in FUTURE_STATES }
        if (unknown.isNotEmpty()) {
            throw DatabaseNewerThanServerException(serverVersion, versionOf(unknown.maxBy { it.installedRank }))
        }
        val lastApplied =
            info
                .applied()
                .filter {
                    it.state.isApplied && it.isVersioned
                }.maxByOrNull { it.installedRank }
        val pending = info.pending().size
        if (pending > 0) log.info("Updating the database: {} change(s) for Magnest {}", pending, serverVersion)
        try {
            flyway.migrate()
        } catch (e: FlywayException) {
            throw DatabaseUpdateFailedException(serverVersion, lastApplied?.let(::versionOf), lastApplied != null, e)
        }
    }

    companion object {
        private val log = LoggerFactory.getLogger(DatabaseUpdate::class.java)
        private val FUTURE_STATES = setOf(MigrationState.FUTURE_SUCCESS, MigrationState.FUTURE_FAILED)
        private const val PREFIX = "magnest "

        /** The value written to `installed_by` for every migration this server applies. */
        fun installedBy(serverVersion: String): String = PREFIX + serverVersion

        /** The Magnest version that applied [migration], or null if it was applied before versions were recorded. */
        fun versionOf(migration: MigrationInfo): String? =
            migration.installedBy?.takeIf { it.startsWith(PREFIX) }?.removePrefix(PREFIX)
    }
}

/** The database was changed by a newer version than this server: going back is safe only with a backup. */
class DatabaseNewerThanServerException(
    val serverVersion: String,
    /** The version that changed it, or null when it is not recorded. */
    val neededVersion: String?,
) : RuntimeException(
        "The database was updated by " + (neededVersion?.let { "Magnest $it" } ?: "a newer version of Magnest") +
            ", which is newer than this version ($serverVersion).",
    )

/** Updating the database failed; nothing was changed, because all migrations of one start share a transaction. */
class DatabaseUpdateFailedException(
    val serverVersion: String,
    /** The version that last changed the database and still works with it, or null when it is not recorded. */
    val workingVersion: String?,
    /** False on a new, empty database. */
    val hadData: Boolean,
    cause: Throwable,
) : RuntimeException("Magnest $serverVersion could not update the database: ${cause.message}", cause)
