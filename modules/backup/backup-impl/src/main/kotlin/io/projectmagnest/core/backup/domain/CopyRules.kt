package io.projectmagnest.core.backup.domain

/** The rules for copies before an update (PRD architecture/backup.md, "Before every update"). */
object CopyRules {
    /** Room kept free on top of the expected size, so that the disk is not filled to the last byte. */
    const val MARGIN_BYTES: Long = 64L * 1024 * 1024

    /**
     * The free space a new copy needs. The database's size on disk is an upper bound for its compressed dump, so a
     * copy that passes this check fits.
     */
    fun requiredBytes(
        databaseBytes: Long,
        dataFolderBytes: Long,
    ): Long = databaseBytes + dataFolderBytes + MARGIN_BYTES

    /** The copies to remove after a new one: all but the newest [keep]. */
    fun toRemove(
        copies: List<CopyManifest>,
        keep: Int,
    ): List<CopyId> = copies.sortedByDescending { it.id.value }.drop(keep).map { it.id }
}
