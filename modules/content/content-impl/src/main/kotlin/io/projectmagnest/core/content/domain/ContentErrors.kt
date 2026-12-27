package io.projectmagnest.core.content.domain

import io.projectmagnest.core.common.error.BadRequestException
import io.projectmagnest.core.common.error.ConflictException
import io.projectmagnest.core.common.error.NotFoundException
import io.projectmagnest.core.common.error.RuleViolationException
import java.time.Duration

/** The item does not exist, is in the trash or belongs to someone else: all answered alike (CORE-ITEM-1). */
class ItemNotFoundException : NotFoundException("content.item-not-found", "The item was not found.")

/** The collection does not exist, is in the trash or belongs to someone else. */
class CollectionNotFoundException :
    NotFoundException("content.collection-not-found", "The collection was not found.")

/** Not a section of this collection, or a deleted one that can no longer be put back (CORE-SEC-3, 8). */
class SectionNotFoundException : NotFoundException("content.section-not-found", "The section was not found.")

/** A section name is empty or longer than 100 characters (CORE-SEC-4). */
class SectionNameInvalidException :
    RuleViolationException("content.section-name-invalid", "A name needs 1 to 100 characters.")

/** The collection already has a section with this name, ignoring upper and lower case (CORE-SEC-4). */
class SectionNameTakenException :
    ConflictException("content.section-name-taken", "This collection already has a section with this name.")

/** The image has no preview of this kind (an animated preview of a still image). */
class PreviewNotFoundException : NotFoundException("content.preview-not-found", "The preview was not found.")

/** A collection name is empty or longer than 100 characters (CORE-COL-3). */
class CollectionNameInvalidException :
    RuleViolationException("content.collection-name-invalid", "A name needs 1 to 100 characters.")

/** "Unsorted" and "Magpie" are names of built-in collections (CORE-COL-3). */
class CollectionNameReservedException :
    RuleViolationException("content.collection-name-reserved", "This name belongs to a built-in collection.")

/** The user already has a collection with this name, ignoring case (CORE-COL-3). */
class CollectionNameTakenException :
    ConflictException("content.collection-name-taken", "You already have a collection with this name.")

/** A collection description longer than 2000 characters. */
class CollectionDescriptionInvalidException :
    RuleViolationException("content.collection-description-invalid", "A description has at most 2000 characters.")

/** An item title longer than 200 characters (CORE-ITEM-3). */
class TitleInvalidException : RuleViolationException("content.title-invalid", "A title has at most 200 characters.")

/** An item description longer than 2000 characters (CORE-ITEM-3). */
class DescriptionInvalidException :
    RuleViolationException("content.description-invalid", "A description has at most 2000 characters.")

/** More items in one request than allowed, or none. */
class TooManyItemsException :
    RuleViolationException("content.too-many-items", "Send 1 to ${ItemSelection.MAX_ITEMS} items at once.")

/** The uploaded file's name is longer than 255 characters. */
class FileNameInvalidException :
    BadRequestException("content.file-name-invalid", "A file name has at most 255 characters.")

/** The page address sent with an image is not an absolute `http` or `https` address of at most 2048 characters. */
class SourceUrlInvalidException :
    BadRequestException("content.source-url-invalid", "The page address must be an http or https address.")

/** The name of the app a screenshot was taken in is longer than 100 characters (MOB-IMG-4). */
class ScreenshotAppInvalidException :
    BadRequestException("content.screenshot-app-invalid", "The app name of a screenshot has at most 100 characters.")

/** The `Idempotency-Key` header is not a UUID. */
class IdempotencyKeyInvalidException :
    BadRequestException("content.idempotency-key-invalid", "The Idempotency-Key must be a UUID.")

/** Another request with the same `Idempotency-Key` is still saving its image; ask again after [retryAfter]. */
class UploadInProgressException(
    retryAfter: Duration,
) : ConflictException(
        "content.upload-in-progress",
        "This image is still being saved by another request.",
        retryAfter,
    )
