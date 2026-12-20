package io.projectmagnest.core.content.application.usecase

import io.projectmagnest.core.content.application.port.ItemRepository
import io.projectmagnest.core.content.application.port.StorageUsageReader
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

/**
 * What items take on disk: which stored files they still point to (asked by storage before it removes files), and how
 * much each user's files take (Admin › Users, CORE-IMG-13). Items in the trash count in both: their files are kept.
 */
open class FileUsageUseCase(
    private val items: ItemRepository,
    private val usage: StorageUsageReader,
) {
    @Transactional(readOnly = true)
    open fun inUse(files: Set<UUID>): Set<UUID> = items.filesInUse(files)

    /**
     * The real size of every file each of the [owners] has saved: a file shared with other users counts in full for
     * each of them, a file in several of one user's items once. Previews are not stored with items, so they never
     * count.
     */
    @Transactional(readOnly = true)
    open fun storageBytes(owners: Set<UUID>): Map<UUID, Long> = usage.storageBytes(owners)
}
