package io.projectmagnest.core.content.domain

import java.net.URI
import java.util.UUID

/**
 * Text a user types, with spaces around it removed; empty means none. [ofOptional] refuses text longer than
 * [maxLength] characters (counted as Unicode code points, like PostgreSQL's `char_length`).
 */
private fun optionalText(
    value: String?,
    maxLength: Int,
    invalid: () -> Exception,
): String? {
    val trimmed = value?.trim().orEmpty()
    if (trimmed.codePointCount(0, trimmed.length) > maxLength) throw invalid()
    return trimmed.ifEmpty { null }
}

/** An item's optional title (CORE-ITEM-3). */
object ItemTitle {
    const val MAX_LENGTH = 200

    fun ofOptional(value: String?): String? = optionalText(value, MAX_LENGTH) { TitleInvalidException() }
}

/** An item's optional description (CORE-ITEM-3). */
object ItemDescription {
    const val MAX_LENGTH = 2000

    fun ofOptional(value: String?): String? = optionalText(value, MAX_LENGTH) { DescriptionInvalidException() }
}

/** A collection's optional description (CORE-COL-5). */
object CollectionDescription {
    const val MAX_LENGTH = 2000

    fun ofOptional(value: String?): String? =
        optionalText(value, MAX_LENGTH) { CollectionDescriptionInvalidException() }
}

/** A collection's name (CORE-COL-3): required, at most 100 characters, not the name of a built-in collection. */
@JvmInline
value class CollectionName private constructor(
    val value: String,
) {
    /**
     * This name, or the first numbered one ("Autumn palette 2", "… 3") that is not in [taken] (lower-case names of
     * the user's collections outside the trash), shortened so that the number fits (CORE-COL-7).
     */
    fun firstFree(taken: Set<String>): CollectionName = CollectionName(firstFreeName(value, taken, MAX_LENGTH))

    companion object {
        const val MAX_LENGTH = 100

        /** Built-in collections, compared ignoring case. */
        private val RESERVED = setOf("unsorted", "magpie")

        fun of(value: String): CollectionName {
            val name = optionalText(value, MAX_LENGTH) { CollectionNameInvalidException() }
            if (name == null) throw CollectionNameInvalidException()
            if (name.lowercase() in RESERVED) throw CollectionNameReservedException()
            return CollectionName(name)
        }
    }
}

/**
 * [value], or the first numbered name ("Autumn palette 2", "… 3") that is not in [taken] (lower-case names),
 * shortened so that the number fits in [maxLength].
 */
private fun firstFreeName(
    value: String,
    taken: Set<String>,
    maxLength: Int,
): String =
    generateSequence(1) { it + 1 }
        .map { number ->
            if (number == 1) {
                value
            } else {
                val suffix = " $number"
                value.take(maxLength - suffix.length).trimEnd() + suffix
            }
        }.first { it.lowercase() !in taken }

/** A section's name (CORE-SEC-4): required, at most 100 characters, unique inside its collection ignoring case. */
@JvmInline
value class SectionName private constructor(
    val value: String,
) {
    /** This name, or the first numbered one that is not in [taken] (lower-case names of the collection's sections). */
    fun firstFree(taken: Set<String>): SectionName = SectionName(firstFreeName(value, taken, MAX_LENGTH))

    companion object {
        const val MAX_LENGTH = 100

        fun of(value: String): SectionName {
            val name = optionalText(value, MAX_LENGTH) { SectionNameInvalidException() }
            return SectionName(name ?: throw SectionNameInvalidException())
        }
    }
}

/**
 * The name of the file on the user's device (CORE-IMG-10): folders, control characters and spaces around it are
 * removed; empty means none.
 */
object UploadFileName {
    const val MAX_LENGTH = 255

    private val CONTROL = Regex("\\p{Cntrl}")

    fun ofOptional(value: String?): String? {
        val withoutFolders = value?.substringAfterLast('/')?.substringAfterLast('\\')
        val clean = withoutFolders?.replace(CONTROL, "")?.trim().orEmpty()
        if (clean.codePointCount(0, clean.length) > MAX_LENGTH) throw FileNameInvalidException()
        return clean.ifEmpty { null }
    }
}

/** Several items chosen at once: 1 to [MAX_ITEMS], repeats ignored. */
object ItemSelection {
    const val MAX_ITEMS = 500

    fun <T> of(ids: kotlin.collections.Collection<T>): Set<T> {
        val distinct = ids.toSet()
        if (distinct.isEmpty() || distinct.size > MAX_ITEMS) throw TooManyItemsException()
        return distinct
    }
}

/**
 * The app a screenshot was taken in, as the phone names it, such as `Instagram` (MOB-IMG-4): only with a screenshot,
 * control characters removed, trimmed, at most [MAX_LENGTH] characters; empty counts as none.
 */
object ScreenshotApp {
    const val MAX_LENGTH = 100

    private val CONTROL = Regex("\\p{Cntrl}")

    fun ofOptional(
        value: String?,
        screenshot: Boolean,
    ): String? {
        if (!screenshot) return null
        val clean = value?.replace(CONTROL, "")?.trim().orEmpty()
        if (clean.codePointCount(0, clean.length) > MAX_LENGTH) throw ScreenshotAppInvalidException()
        return clean.ifEmpty { null }
    }
}

/** The address of the page an image was saved from (EXT-IMG-1): stored as sent, never opened by the server. */
object SourceUrl {
    const val MAX_LENGTH = 2048

    fun ofOptional(value: String?): String? {
        if (value.isNullOrEmpty()) return null
        val uri = value.takeIf { it.length <= MAX_LENGTH }?.let { runCatching { URI(it) }.getOrNull() }
        val scheme = uri?.scheme?.lowercase()
        if ((scheme != "http" && scheme != "https") || uri.host.isNullOrEmpty()) throw SourceUrlInvalidException()
        return value
    }
}

/** The client's key for one upload (`Idempotency-Key`), a UUID: repeats with it never save the image twice. */
object IdempotencyKey {
    fun ofOptional(value: String?): UUID? {
        if (value == null) return null
        val trimmed = value.trim()
        if (trimmed.length != UUID_LENGTH) throw IdempotencyKeyInvalidException()
        return try {
            UUID.fromString(trimmed)
        } catch (_: IllegalArgumentException) {
            throw IdempotencyKeyInvalidException()
        }
    }

    private const val UUID_LENGTH = 36
}
