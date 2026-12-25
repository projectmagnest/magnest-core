package io.projectmagnest.core.content.adapter.outbound.persistence

import io.projectmagnest.core.content.adapter.outbound.persistence.jooq.tables.references.COLLECTION_ITEM
import io.projectmagnest.core.content.adapter.outbound.persistence.jooq.tables.references.IMAGE_ITEM
import io.projectmagnest.core.content.adapter.outbound.persistence.jooq.tables.references.ITEM
import io.projectmagnest.core.content.domain.CompressionInfo
import io.projectmagnest.core.content.domain.ImageFile
import io.projectmagnest.core.content.domain.ImageItem
import io.projectmagnest.core.content.domain.ImageKind
import org.jooq.Field
import org.jooq.Record
import org.jooq.Table
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneOffset

/** Columns of an image item, as [toImage] reads them. */
internal val IMAGE_FIELDS: List<Field<*>> =
    listOf(
        ITEM.ID,
        ITEM.OWNER_ID,
        ITEM.TITLE,
        ITEM.DESCRIPTION,
        ITEM.FILE_NAME,
        ITEM.SOURCE_URL,
        ITEM.CREATED_AT,
        IMAGE_ITEM.FILE_ID,
        IMAGE_ITEM.FORMAT,
        IMAGE_ITEM.WIDTH,
        IMAGE_ITEM.HEIGHT,
        IMAGE_ITEM.SIZE,
        IMAGE_ITEM.ANIMATED,
        IMAGE_ITEM.ANIMATED_PREVIEW,
        IMAGE_ITEM.SCREENSHOT,
        IMAGE_ITEM.SCREENSHOT_APP,
        IMAGE_ITEM.STORED_AS,
        IMAGE_ITEM.COMPRESS_MAX_SIDE,
        IMAGE_ITEM.COMPRESS_QUALITY,
        IMAGE_ITEM.ORIGINAL_WIDTH,
        IMAGE_ITEM.ORIGINAL_HEIGHT,
        IMAGE_ITEM.ORIGINAL_SIZE,
        IMAGE_ITEM.KEEP_ORIGINAL,
    )

/** `item` with its `image_item`. */
internal val IMAGES: Table<*> = ITEM.join(IMAGE_ITEM).on(IMAGE_ITEM.ITEM_ID.eq(ITEM.ID))

/** `collection_item` with the image items it points to. */
internal val COLLECTION_IMAGES: Table<*> =
    COLLECTION_ITEM
        .join(ITEM)
        .on(ITEM.ID.eq(COLLECTION_ITEM.ITEM_ID))
        .join(IMAGE_ITEM)
        .on(IMAGE_ITEM.ITEM_ID.eq(ITEM.ID))

/**
 * Reads [IMAGE_FIELDS]; with [withAddedAt] also `collection_item.added_at`. [from]: the derived table the columns were
 * selected from, if they come from one.
 */
internal fun Record.toImage(
    withAddedAt: Boolean = false,
    from: Table<*>? = null,
): ImageItem {
    fun <T> value(field: Field<T>): T = get(from?.field(field) ?: field)

    return ImageItem(
        id = value(ITEM.ID)!!,
        owner = value(ITEM.OWNER_ID)!!,
        title = value(ITEM.TITLE),
        description = value(ITEM.DESCRIPTION),
        fileName = value(ITEM.FILE_NAME),
        sourceUrl = value(ITEM.SOURCE_URL),
        file =
            ImageFile(
                fileId = value(IMAGE_ITEM.FILE_ID)!!,
                format = ImageKind.ofStored(value(IMAGE_ITEM.FORMAT)!!),
                width = value(IMAGE_ITEM.WIDTH)!!,
                height = value(IMAGE_ITEM.HEIGHT)!!,
                size = value(IMAGE_ITEM.SIZE)!!,
                animated = value(IMAGE_ITEM.ANIMATED)!!,
                animatedPreview = value(IMAGE_ITEM.ANIMATED_PREVIEW)!!,
                compression =
                    if (value(IMAGE_ITEM.STORED_AS) == STORED_COMPRESSED) {
                        CompressionInfo(
                            maxSide = value(IMAGE_ITEM.COMPRESS_MAX_SIDE)!!,
                            quality = value(IMAGE_ITEM.COMPRESS_QUALITY)!!,
                            originalWidth = value(IMAGE_ITEM.ORIGINAL_WIDTH),
                            originalHeight = value(IMAGE_ITEM.ORIGINAL_HEIGHT),
                            originalSize = value(IMAGE_ITEM.ORIGINAL_SIZE),
                        )
                    } else {
                        null
                    },
            ),
        savedAt = value(ITEM.CREATED_AT)!!.toInstant(),
        addedAt = if (withAddedAt) value(COLLECTION_ITEM.ADDED_AT)!!.toInstant() else null,
        screenshot = value(IMAGE_ITEM.SCREENSHOT)!!,
        screenshotApp = value(IMAGE_ITEM.SCREENSHOT_APP),
        keepOriginal = value(IMAGE_ITEM.KEEP_ORIGINAL)!!,
    )
}

/** `image_item.stored_as` values (CORE-COMP-1); NULL means not looked at yet, read as an original. */
internal const val STORED_ORIGINAL = "original"
internal const val STORED_COMPRESSED = "compressed"

internal fun CompressionInfo?.storedAs(): String = if (this == null) STORED_ORIGINAL else STORED_COMPRESSED

internal fun Instant.utc(): OffsetDateTime = atOffset(ZoneOffset.UTC)
