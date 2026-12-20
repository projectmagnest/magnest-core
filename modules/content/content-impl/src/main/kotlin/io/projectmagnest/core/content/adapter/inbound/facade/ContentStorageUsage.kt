package io.projectmagnest.core.content.adapter.inbound.facade

import io.projectmagnest.core.content.application.usecase.FileUsageUseCase
import io.projectmagnest.core.users.api.StorageUsage
import io.projectmagnest.core.users.api.UserId

/** Tells users how much storage each library takes, for Admin › Users (CORE-IMG-13, CORE-USER-4). */
class ContentStorageUsage(
    private val usage: FileUsageUseCase,
) : StorageUsage {
    override fun bytesByUser(users: Collection<UserId>): Map<UserId, Long> =
        usage.storageBytes(users.map { it.value }.toSet()).mapKeys { (owner, _) -> UserId(owner) }
}
