package io.projectmagnest.core.content.adapter.inbound.rest

import io.projectmagnest.core.common.paging.Page
import io.projectmagnest.core.content.application.usecase.ItemDetailResult
import io.projectmagnest.core.content.domain.Collection
import io.projectmagnest.core.content.domain.CompressionRules
import io.projectmagnest.core.content.domain.ImageFile
import io.projectmagnest.core.content.domain.ImageItem
import io.projectmagnest.core.content.domain.Section
import io.projectmagnest.core.openapi.content.model.CollectionRef
import io.projectmagnest.core.openapi.content.model.GridImage
import io.projectmagnest.core.openapi.content.model.GridImagePage
import io.projectmagnest.core.openapi.content.model.ImageFormat
import io.projectmagnest.core.openapi.content.model.ImageStorage
import io.projectmagnest.core.openapi.content.model.ItemDetail
import io.projectmagnest.core.openapi.content.model.SectionRef
import io.projectmagnest.core.openapi.content.model.StoredAs
import io.projectmagnest.core.storage.api.FileContent
import org.springframework.core.io.InputStreamResource
import org.springframework.core.io.Resource
import org.springframework.http.CacheControl
import org.springframework.http.HttpHeaders
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import java.time.Duration
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneOffset
import io.projectmagnest.core.openapi.content.model.Collection as ApiCollection
import io.projectmagnest.core.openapi.content.model.Section as ApiSection

/** Stored files and previews never change: the browser may keep them for a year. */
private val FILE_CACHE_TIME: Duration = Duration.ofDays(365)

internal fun Instant.toApi(): OffsetDateTime = atOffset(ZoneOffset.UTC)

internal fun ImageItem.toGridImage() =
    GridImage(
        id = id,
        width = file.width,
        height = file.height,
        format = ImageFormat.valueOf(file.format.name),
        animated = file.animated,
        animatedPreview = file.animatedPreview,
        savedAt = savedAt.toApi(),
        title = title,
        addedAt = addedAt?.toApi(),
    )

internal fun Page<ImageItem>.toApi() = GridImagePage(items = items.map { it.toGridImage() }, nextCursor = next?.value)

internal fun Collection.toApi() =
    ApiCollection(
        id = id,
        name = name,
        imageCount = imageCount,
        newestImages = newestImages.map { it.toGridImage() },
        createdAt = createdAt.toApi(),
        description = description,
        sectionCount = sectionCount,
        imagesOutsideSections = imagesOutsideSections,
        hidden = hidden,
    )

internal fun Section.toApi() =
    ApiSection(
        id = id,
        collectionId = collectionId,
        name = name,
        imageCount = imageCount,
        createdAt = createdAt.toApi(),
        newestImage = newestImage?.toGridImage(),
    )

/**
 * A stored file or preview. Files never change once stored, so the browser keeps them for a year; they are only
 * ever shown as images (`nosniff`, no scripts even when opened directly).
 */
internal fun FileContent.toResponse(): ResponseEntity<Resource> =
    ResponseEntity
        .ok()
        .cacheControl(CacheControl.maxAge(FILE_CACHE_TIME).cachePrivate().immutable())
        .contentType(MediaType.parseMediaType(mimeType))
        .contentLength(size)
        .headers(fileHeaders())
        .body(InputStreamResource(open()))

internal fun fileHeaders(): HttpHeaders =
    HttpHeaders().apply {
        set("X-Content-Type-Options", "nosniff")
        set("Content-Security-Policy", "default-src 'none'")
    }

/** How the file is stored (CORE-COMP-1). */
internal fun ImageFile.storedAs(): StoredAs = if (compression == null) StoredAs.ORIGINAL else StoredAs.COMPRESSED

/** The storage part of the item view (CORE-COMP-1, 2, 3). */
internal fun ImageItem.toStorage() =
    ImageStorage(
        storedAs = file.storedAs(),
        maxSide = file.compression?.maxSide,
        quality = file.compression?.quality,
        originalWidth = file.compression?.originalWidth,
        originalHeight = file.compression?.originalHeight,
        originalSize = file.compression?.originalSize,
        keepOriginal = keepOriginal,
        canCompress = CompressionRules.canCompress(file),
        suggestCompress = CompressionRules.suggest(file, keepOriginal),
    )

internal fun ItemDetailResult.toApi() =
    ItemDetail(
        image = image.toGridImage(),
        propertySize = image.file.size,
        collections =
            collections.map { ref ->
                CollectionRef(ref.id, ref.name, ref.section?.let { SectionRef(it.id, it.name) })
            },
        description = image.description,
        fileName = image.fileName,
        sourceUrl = image.sourceUrl,
        screenshot = image.screenshot,
        screenshotApp = image.screenshotApp,
        storage = image.toStorage(),
        previousId = neighbours.previous,
        nextId = neighbours.next,
        position = neighbours.position,
        count = neighbours.count,
    )
