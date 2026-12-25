package io.projectmagnest.core.backup.application.port

import java.io.InputStream
import java.io.OutputStream

/** Copies the whole database out and puts such a copy back. */
interface DatabaseCopier {
    /** The database's size on disk. */
    fun sizeBytes(): Long

    /** The newest database update applied (Flyway version), or null for an empty database. */
    fun newestUpdate(): String?

    /** Writes a consistent copy of the database to [target]. Throws `IOException` when it fails. */
    fun dump(target: OutputStream)

    /**
     * Replaces everything in the database with the copy from [source], in one transaction: when it fails, the
     * database stays as it was. Throws `IOException` when it fails.
     */
    fun replaceWith(source: InputStream)
}
