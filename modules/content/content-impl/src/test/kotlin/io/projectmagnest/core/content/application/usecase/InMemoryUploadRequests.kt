package io.projectmagnest.core.content.application.usecase

import io.projectmagnest.core.content.application.port.UploadClaim
import io.projectmagnest.core.content.application.port.UploadRequestRepository
import io.projectmagnest.core.content.domain.ImageItem
import io.projectmagnest.core.content.domain.NewImage
import java.time.Instant
import java.util.UUID

/** Upload keys in memory; [complete] stands in for what `insertImage` does in the database. */
class InMemoryUploadRequests : UploadRequestRepository {
    data class Row(
        val createdAt: Instant,
        val image: ImageItem? = null,
    )

    val rows = mutableMapOf<Pair<UUID, UUID>, Row>()

    /** Called once per claim, before it is answered: lets a test change the state "meanwhile". */
    var beforeClaim: () -> Unit = {}

    override fun claim(
        owner: UUID,
        key: UUID,
        now: Instant,
        staleBefore: Instant,
    ): UploadClaim {
        beforeClaim()
        val row = rows[owner to key]
        return when {
            row == null -> UploadClaim.Claimed.also { rows[owner to key] = Row(now) }
            row.image != null -> UploadClaim.Done(row.image)
            row.createdAt.isBefore(staleBefore) -> UploadClaim.Claimed.also { rows[owner to key] = Row(now) }
            else -> UploadClaim.Pending
        }
    }

    override fun release(
        owner: UUID,
        key: UUID,
    ) {
        if (rows[owner to key]?.image == null) rows.remove(owner to key)
    }

    override fun deleteCreatedBefore(cutoff: Instant): Int {
        val old = rows.filterValues { it.createdAt.isBefore(cutoff) }.keys
        old.forEach(rows::remove)
        return old.size
    }

    fun complete(image: NewImage) {
        val key = image.owner to (image.idempotencyKey ?: return)
        rows[key] =
            rows.getValue(key).copy(
                image = ImageItem(image.id, image.owner, null, null, image.fileName, null, image.file, image.savedAt),
            )
    }
}
