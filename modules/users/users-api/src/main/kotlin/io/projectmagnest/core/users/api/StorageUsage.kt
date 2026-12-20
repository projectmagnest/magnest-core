package io.projectmagnest.core.users.api

/**
 * How much storage each user's library takes, for Admin › Users (CORE-USER-4, CORE-IMG-13). Implemented by content
 * (`ContentStorageUsage`); without an implementation users counts 0.
 *
 * Rule for implementations: the real size of every file the user has saved. A file several users have counts in full
 * for each of them, even though it is stored only once; a file in several of one user's items counts once. Items in
 * the trash count; previews and the Magpie artworks do not.
 */
fun interface StorageUsage {
    /** Bytes per user; users without anything may be missing from the answer (they count as 0). */
    fun bytesByUser(users: Collection<UserId>): Map<UserId, Long>
}
