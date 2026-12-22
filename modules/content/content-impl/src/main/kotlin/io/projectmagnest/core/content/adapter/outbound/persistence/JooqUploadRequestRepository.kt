package io.projectmagnest.core.content.adapter.outbound.persistence

import io.projectmagnest.core.content.adapter.outbound.persistence.jooq.tables.references.UPLOAD_REQUEST
import io.projectmagnest.core.content.application.port.UploadClaim
import io.projectmagnest.core.content.application.port.UploadRequestRepository
import io.projectmagnest.core.content.domain.CompressionInfo
import io.projectmagnest.core.content.domain.ImageFile
import io.projectmagnest.core.content.domain.ImageItem
import io.projectmagnest.core.content.domain.ImageKind
import io.projectmagnest.core.content.domain.NewImage
import org.jooq.DSLContext
import org.jooq.Record
import org.springframework.stereotype.Repository
import java.time.Instant
import java.util.UUID

/** Idempotency keys of uploads in `content.upload_request`; see [UploadRequestRepository]. */
@Repository
class JooqUploadRequestRepository(
    private val dsl: DSLContext,
) : UploadRequestRepository {
    override fun claim(
        owner: UUID,
        key: UUID,
        now: Instant,
        staleBefore: Instant,
    ): UploadClaim {
        val inserted =
            dsl
                .insertInto(UPLOAD_REQUEST)
                .set(UPLOAD_REQUEST.OWNER_ID, owner)
                .set(UPLOAD_REQUEST.IDEMPOTENCY_KEY, key)
                .set(UPLOAD_REQUEST.CREATED_AT, now.utc())
                .onConflictDoNothing()
                .execute()
        // Not inserted and gone again: released in between, so claim once more.
        val row = if (inserted == 1) null else find(owner, key)
        return when {
            inserted == 1 -> UploadClaim.Claimed
            row == null -> claim(owner, key, now, staleBefore)
            row.get(UPLOAD_REQUEST.ITEM_ID) != null -> UploadClaim.Done(row.toAnswer())
            takeOver(row, now, staleBefore) -> UploadClaim.Claimed
            else -> UploadClaim.Pending
        }
    }

    /** A pending claim is taken over only if it is stale, and only by one request (the update checks the old time). */
    private fun takeOver(
        row: Record,
        now: Instant,
        staleBefore: Instant,
    ): Boolean =
        row.get(UPLOAD_REQUEST.CREATED_AT)!!.toInstant().isBefore(staleBefore) &&
            dsl
                .update(UPLOAD_REQUEST)
                .set(UPLOAD_REQUEST.CREATED_AT, now.utc())
                .where(UPLOAD_REQUEST.OWNER_ID.eq(row.get(UPLOAD_REQUEST.OWNER_ID)))
                .and(UPLOAD_REQUEST.IDEMPOTENCY_KEY.eq(row.get(UPLOAD_REQUEST.IDEMPOTENCY_KEY)))
                .and(UPLOAD_REQUEST.ITEM_ID.isNull)
                .and(UPLOAD_REQUEST.CREATED_AT.eq(row.get(UPLOAD_REQUEST.CREATED_AT)))
                .execute() == 1

    override fun release(
        owner: UUID,
        key: UUID,
    ) {
        dsl
            .deleteFrom(UPLOAD_REQUEST)
            .where(UPLOAD_REQUEST.OWNER_ID.eq(owner))
            .and(UPLOAD_REQUEST.IDEMPOTENCY_KEY.eq(key))
            .and(UPLOAD_REQUEST.ITEM_ID.isNull)
            .execute()
    }

    override fun deleteCreatedBefore(cutoff: Instant): Int =
        dsl.deleteFrom(UPLOAD_REQUEST).where(UPLOAD_REQUEST.CREATED_AT.lt(cutoff.utc())).execute()

    private fun find(
        owner: UUID,
        key: UUID,
    ): Record? =
        dsl
            .selectFrom(UPLOAD_REQUEST)
            .where(UPLOAD_REQUEST.OWNER_ID.eq(owner))
            .and(UPLOAD_REQUEST.IDEMPOTENCY_KEY.eq(key))
            .fetchOne()

    private fun Record.toAnswer() =
        ImageItem(
            id = get(UPLOAD_REQUEST.ITEM_ID)!!,
            owner = get(UPLOAD_REQUEST.OWNER_ID)!!,
            title = null,
            description = null,
            fileName = get(UPLOAD_REQUEST.FILE_NAME),
            sourceUrl = null,
            file =
                ImageFile(
                    fileId = get(UPLOAD_REQUEST.FILE_ID)!!,
                    format = ImageKind.ofStored(get(UPLOAD_REQUEST.FORMAT)!!),
                    width = get(UPLOAD_REQUEST.WIDTH)!!,
                    height = get(UPLOAD_REQUEST.HEIGHT)!!,
                    size = get(UPLOAD_REQUEST.SIZE)!!,
                    animated = get(UPLOAD_REQUEST.ANIMATED)!!,
                    animatedPreview = get(UPLOAD_REQUEST.ANIMATED_PREVIEW)!!,
                    compression =
                        if (get(UPLOAD_REQUEST.STORED_AS) == STORED_COMPRESSED) {
                            CompressionInfo(
                                get(UPLOAD_REQUEST.COMPRESS_MAX_SIDE)!!,
                                get(UPLOAD_REQUEST.COMPRESS_QUALITY)!!,
                            )
                        } else {
                            null
                        },
                ),
            savedAt = get(UPLOAD_REQUEST.SAVED_AT)!!.toInstant(),
        )

    internal companion object {
        /** Completes the key of [image] with what the answer shows; called in the item's transaction. */
        fun DSLContext.completeUpload(image: NewImage) {
            val key = image.idempotencyKey ?: return
            val file = image.file
            update(UPLOAD_REQUEST)
                .set(UPLOAD_REQUEST.ITEM_ID, image.id)
                .set(UPLOAD_REQUEST.FILE_ID, file.fileId)
                .set(UPLOAD_REQUEST.FORMAT, file.format.stored)
                .set(UPLOAD_REQUEST.WIDTH, file.width)
                .set(UPLOAD_REQUEST.HEIGHT, file.height)
                .set(UPLOAD_REQUEST.SIZE, file.size)
                .set(UPLOAD_REQUEST.ANIMATED, file.animated)
                .set(UPLOAD_REQUEST.ANIMATED_PREVIEW, file.animatedPreview)
                .set(UPLOAD_REQUEST.STORED_AS, file.compression.storedAs())
                .set(UPLOAD_REQUEST.COMPRESS_MAX_SIDE, file.compression?.maxSide)
                .set(UPLOAD_REQUEST.COMPRESS_QUALITY, file.compression?.quality)
                .set(UPLOAD_REQUEST.FILE_NAME, image.fileName)
                .set(UPLOAD_REQUEST.SAVED_AT, image.savedAt.utc())
                .where(UPLOAD_REQUEST.OWNER_ID.eq(image.owner))
                .and(UPLOAD_REQUEST.IDEMPOTENCY_KEY.eq(key))
                .execute()
        }
    }
}
