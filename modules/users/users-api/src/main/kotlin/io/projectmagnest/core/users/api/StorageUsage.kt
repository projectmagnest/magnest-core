package io.projectmagnest.core.users.api

/**
 * How much storage each user's library takes, for Admin › Users (CORE-USER-4). Implemented by the context that
 * stores content; until one does, users counts 0.
 *
 * Rule for implementations: a file counts for every user who has it in their library, even though it is stored only
 * once; originals and previews both count.
 */
fun interface StorageUsage {
    /** Bytes per user; users without anything may be missing from the answer (they count as 0). */
    fun bytesByUser(users: Collection<UserId>): Map<UserId, Long>
}
