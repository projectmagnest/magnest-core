package io.projectmagnest.core.backup.api

/**
 * Puts back a copy before an update when the updater asked for it (CORE-UPD-6, 8): the updater writes a restore
 * request when a new version did not start, then starts this version again. Called once on start by `:app`, before
 * the database is updated and before anything reads the database or the keys, because the new version may already
 * have changed them. Throws when a request exists but cannot be carried out; the server must then not start.
 */
fun interface RestoreBeforeStart {
    /** Returns the copy that was put back, or null when nothing was requested. */
    fun restoreIfRequested(): UpdateCopy?
}
