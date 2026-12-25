package io.projectmagnest.core.backup.api

/**
 * The copy of the database and the server's keys made before every update (CORE-UPD-8), kept on the server in the
 * `magnest-backups` volume. Images are not copied: updates never change them. See modules/backup/docs/update-copies.md.
 */
interface UpdateCopies {
    /**
     * Makes a new copy and keeps only the newest ones ([KEEP]). Throws [UpdateCopyFailedException] when it cannot be
     * made, for example because the disk is full; then nothing has changed and the update must not start.
     */
    fun make(): UpdateCopy

    /** The complete copies, newest first. */
    fun list(): List<UpdateCopy>

    companion object {
        /** How many copies are kept: the last 3 updates (PRD architecture/backup.md). */
        const val KEEP = 3
    }
}
