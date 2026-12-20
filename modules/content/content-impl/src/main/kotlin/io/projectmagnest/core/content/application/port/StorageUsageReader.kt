package io.projectmagnest.core.content.application.port

import java.util.UUID

/** How much the users' stored files take (Admin › Users, CORE-IMG-13). */
fun interface StorageUsageReader {
    /**
     * Bytes of the stored files each of the [owners] has in their items, items in the trash included; a file in
     * several of one owner's items counts once. Owners without items are missing.
     */
    fun storageBytes(owners: Set<UUID>): Map<UUID, Long>
}
