package io.projectmagnest.core.storage.api

/**
 * Removing stored files right after the last item that used them was deleted for good (CORE-TRASH-4, 5), so that the
 * space is free at once. Called by content after its rows are gone (rows first, files afterwards). A file that is
 * still used ([FileUsage]) or was saved or reused in the last hour (an upload that is about to point to it) stays;
 * the daily clean-up removes it later if nothing uses it. Needs no free disk space.
 */
fun interface FileRelease {
    /** Removes those of [ids] that nothing uses any more, with their previews; answers how many. */
    fun releaseIfUnused(ids: Collection<StoredFileId>): Int
}
