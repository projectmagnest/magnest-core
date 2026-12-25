package io.projectmagnest.core.app.command

import io.projectmagnest.core.backup.api.UpdateCopies
import io.projectmagnest.core.backup.api.UpdateCopyFailedException
import org.springframework.stereotype.Component
import java.io.PrintStream
import java.util.Locale

/**
 * `magnest-admin copy-before-update` (CORE-UPD-8): the same copy of the database and the keys that the Update
 * button makes, for an admin who updates by hand. Run it in the running container before changing the version.
 */
@Component
class CopyBeforeUpdateCommand(
    private val copies: UpdateCopies,
) {
    /** Returns the exit code: 0 done, 1 the copy could not be made, 2 wrong usage. */
    fun run(
        arguments: List<String>,
        out: PrintStream,
    ): Int {
        if (arguments.isNotEmpty()) {
            out.println(USAGE)
            return WRONG_USAGE
        }
        return try {
            val copy = copies.make()
            out.println("Made a copy of the database and the keys: ${copy.id} (${megabytes(copy.sizeBytes)}).")
            out.println("It is in the magnest-backups volume; the last ${UpdateCopies.KEEP} copies are kept.")
            out.println("If the new version does not start, go back to this copy with Magnest ${copy.version}:")
            out.println()
            out.println("    docker compose exec magnest magnest-admin go-back ${copy.id}")
            out.println()
            out.println("then set MAGNEST_VERSION=${copy.version} in .env and run docker compose up -d.")
            out.println("(If Magnest is not running, use: docker compose run --rm --no-deps --entrypoint magnest-admin")
            out.println(" magnest go-back ${copy.id})")
            0
        } catch (e: UpdateCopyFailedException) {
            out.println(
                when (e.code) {
                    UpdateCopyFailedException.NOT_ENOUGH_SPACE -> {
                        "Not enough free space for the copy: ${megabytes(e.requiredBytes ?: 0)} needed, " +
                            "${megabytes(e.freeBytes ?: 0)} free on the disk of the magnest-backups volume."
                    }

                    else -> {
                        "The copy could not be made: ${e.cause?.message ?: e.message}"
                    }
                },
            )
            out.println("Do not update until a copy could be made.")
            FAILED
        }
    }

    private fun megabytes(bytes: Long) = String.format(Locale.ROOT, "%.1f MB", bytes / BYTES_PER_MB)

    companion object {
        const val NAME = "copy-before-update"
        const val FAILED = 1
        const val WRONG_USAGE = 2
        const val USAGE = "Usage: magnest-admin copy-before-update"
        private const val BYTES_PER_MB = 1024.0 * 1024.0
    }
}
