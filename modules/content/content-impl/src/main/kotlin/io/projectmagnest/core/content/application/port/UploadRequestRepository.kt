package io.projectmagnest.core.content.application.port

import io.projectmagnest.core.content.domain.ImageItem
import java.time.Instant
import java.util.UUID

/** What a request with an `Idempotency-Key` finds when it claims the key. */
sealed interface UploadClaim {
    /** The key is this request's now; it saves the image. */
    data object Claimed : UploadClaim

    /** Another request with the key is still saving. */
    data object Pending : UploadClaim

    /** The key already saved this image: the answer to send again. */
    data class Done(
        val image: ImageItem,
    ) : UploadClaim
}

/**
 * Uploads with an `Idempotency-Key` (`content.upload_request`): an image is never saved twice because a client sent
 * its request again (PRD backend "Repeated requests", EXT-QUEUE-3). Each call is its own short transaction; the key
 * is completed by [ItemRepository.insertImage] together with the item.
 */
interface UploadRequestRepository {
    /**
     * Claims [key] of [owner] at [now]. A pending claim made before [staleBefore] belongs to a request that died;
     * it is taken over.
     */
    fun claim(
        owner: UUID,
        key: UUID,
        now: Instant,
        staleBefore: Instant,
    ): UploadClaim

    /** Gives up a pending claim, so the key can be sent again (a duplicate held back, an error). */
    fun release(
        owner: UUID,
        key: UUID,
    )

    /** Forgets keys created before [cutoff]; answers how many. */
    fun deleteCreatedBefore(cutoff: Instant): Int
}
