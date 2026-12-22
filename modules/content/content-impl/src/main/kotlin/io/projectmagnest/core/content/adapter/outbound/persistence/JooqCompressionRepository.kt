package io.projectmagnest.core.content.adapter.outbound.persistence

import io.projectmagnest.core.content.adapter.outbound.persistence.jooq.tables.references.IMAGE_ITEM
import io.projectmagnest.core.content.adapter.outbound.persistence.jooq.tables.references.ITEM
import io.projectmagnest.core.content.application.port.CompressionRepository
import io.projectmagnest.core.content.domain.CompressionInfo
import io.projectmagnest.core.content.domain.ImageFile
import io.projectmagnest.core.content.domain.ImageItem
import org.jooq.DSLContext
import org.jooq.impl.DSL.count
import org.jooq.impl.DSL.selectOne
import org.springframework.stereotype.Repository
import java.util.UUID

/** Compression details in `content.image_item` (CORE-COMP-1 to 5). */
@Repository
class JooqCompressionRepository(
    private val dsl: DSLContext,
) : CompressionRepository {
    override fun imagesOf(
        owner: UUID,
        ids: Collection<UUID>,
    ): List<ImageItem> =
        if (ids.isEmpty()) {
            emptyList()
        } else {
            dsl
                .select(IMAGE_FIELDS)
                .from(IMAGES)
                .where(ITEM.ID.`in`(ids))
                .and(ITEM.OWNER_ID.eq(owner))
                .and(ITEM.DELETED_AT.isNull)
                .fetch { it.toImage() }
        }

    override fun sharedFiles(files: Collection<UUID>): Set<UUID> =
        if (files.isEmpty()) {
            emptySet()
        } else {
            dsl
                .select(IMAGE_ITEM.FILE_ID)
                .from(IMAGE_ITEM)
                .where(IMAGE_ITEM.FILE_ID.`in`(files))
                .groupBy(IMAGE_ITEM.FILE_ID)
                .having(count().gt(1))
                .fetchSet(IMAGE_ITEM.FILE_ID)
                .filterNotNull()
                .toSet()
        }

    override fun keepOriginal(
        owner: UUID,
        id: UUID,
    ): Boolean =
        dsl
            .update(IMAGE_ITEM)
            .set(IMAGE_ITEM.KEEP_ORIGINAL, true)
            .where(IMAGE_ITEM.ITEM_ID.eq(id))
            .andExists(ownImageOutsideTrash(owner, id))
            .execute() == 1

    override fun replaceFile(
        owner: UUID,
        id: UUID,
        oldFile: UUID,
        newFile: ImageFile,
    ): Boolean {
        val compression = newFile.compression
        return dsl
            .update(IMAGE_ITEM)
            .set(IMAGE_ITEM.FILE_ID, newFile.fileId)
            .set(IMAGE_ITEM.FORMAT, newFile.format.stored)
            .set(IMAGE_ITEM.WIDTH, newFile.width)
            .set(IMAGE_ITEM.HEIGHT, newFile.height)
            .set(IMAGE_ITEM.SIZE, newFile.size)
            .set(IMAGE_ITEM.ANIMATED, newFile.animated)
            .set(IMAGE_ITEM.ANIMATED_PREVIEW, newFile.animatedPreview)
            .set(IMAGE_ITEM.STORED_AS, compression.storedAs())
            .set(IMAGE_ITEM.COMPRESS_MAX_SIDE, compression?.maxSide)
            .set(IMAGE_ITEM.COMPRESS_QUALITY, compression?.quality)
            .set(IMAGE_ITEM.ORIGINAL_WIDTH, compression?.originalWidth)
            .set(IMAGE_ITEM.ORIGINAL_HEIGHT, compression?.originalHeight)
            .set(IMAGE_ITEM.ORIGINAL_SIZE, compression?.originalSize)
            .where(IMAGE_ITEM.ITEM_ID.eq(id))
            .and(IMAGE_ITEM.FILE_ID.eq(oldFile))
            .and(IMAGE_ITEM.STORED_AS.isDistinctFrom(STORED_COMPRESSED))
            .andExists(ownImageOutsideTrash(owner, id))
            .execute() == 1
    }

    override fun withUnknownStorage(limit: Int): Map<UUID, UUID> =
        dsl
            .select(IMAGE_ITEM.ITEM_ID, IMAGE_ITEM.FILE_ID)
            .from(IMAGE_ITEM)
            .where(IMAGE_ITEM.STORED_AS.isNull)
            .orderBy(IMAGE_ITEM.ITEM_ID)
            .limit(limit)
            .fetchMap({ it.value1()!! }, { it.value2()!! })

    override fun recordStorage(
        items: Collection<UUID>,
        compressed: Set<UUID>,
    ) {
        val before = CompressionInfo.BEFORE_SETTINGS
        val (packed, originals) = items.partition { it in compressed }
        if (packed.isNotEmpty()) {
            dsl
                .update(IMAGE_ITEM)
                .set(IMAGE_ITEM.STORED_AS, STORED_COMPRESSED)
                .set(IMAGE_ITEM.COMPRESS_MAX_SIDE, before.maxSide)
                .set(IMAGE_ITEM.COMPRESS_QUALITY, before.quality)
                .where(IMAGE_ITEM.ITEM_ID.`in`(packed))
                .and(IMAGE_ITEM.STORED_AS.isNull)
                .execute()
        }
        if (originals.isNotEmpty()) {
            dsl
                .update(IMAGE_ITEM)
                .set(IMAGE_ITEM.STORED_AS, STORED_ORIGINAL)
                .where(IMAGE_ITEM.ITEM_ID.`in`(originals))
                .and(IMAGE_ITEM.STORED_AS.isNull)
                .execute()
        }
    }

    private fun ownImageOutsideTrash(
        owner: UUID,
        id: UUID,
    ) = selectOne()
        .from(ITEM)
        .where(ITEM.ID.eq(id))
        .and(ITEM.OWNER_ID.eq(owner))
        .and(ITEM.DELETED_AT.isNull)
}
