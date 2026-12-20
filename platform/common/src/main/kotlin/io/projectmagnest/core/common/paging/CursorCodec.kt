package io.projectmagnest.core.common.paging

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.Base64

/**
 * The text form of a [PageCursor]: `v1.<fingerprint>.<value 1>.<value 2>…`, each value the Base64url (no padding)
 * of its UTF-8 text. The fingerprint names the listing, its sort and its filters, so a cursor is refused when it is
 * used with another list, sort or filter. Decoding is strict: anything that this codec did not write in exactly this
 * form is refused with `paging.cursor-invalid`, never with another error.
 *
 * Values are text; the listing (platform:persistence `KeysetListing`) turns its typed sort keys into text and back.
 */
object CursorCodec {
    private const val VERSION = "v1"
    private const val SEPARATOR = '.'
    private const val FINGERPRINT_BYTES = 9
    private val CURSOR_CHARACTERS = Regex("^[A-Za-z0-9_.-]+$")
    private val encoder = Base64.getUrlEncoder().withoutPadding()
    private val decoder = Base64.getUrlDecoder()

    /**
     * A short, stable digest of [parts] (listing name, sort keys with direction, filter values). Equal parts give an
     * equal fingerprint; any change gives another one with overwhelming probability.
     */
    fun fingerprint(parts: List<String>): String {
        val digest = MessageDigest.getInstance("SHA-256")
        parts.forEach { part ->
            val bytes = part.toByteArray(StandardCharsets.UTF_8)
            // Length first, so ["ab", "c"] and ["a", "bc"] differ.
            digest.update(ByteBuffer.allocate(Int.SIZE_BYTES).putInt(bytes.size).array())
            digest.update(bytes)
        }
        return encoder.encodeToString(digest.digest().copyOf(FINGERPRINT_BYTES))
    }

    /** The cursor for the sort [values] of the last item of a page. */
    fun encode(
        fingerprint: String,
        values: List<String>,
    ): PageCursor {
        require(values.isNotEmpty()) { "A cursor needs at least one sort value" }
        val text =
            (
                listOf(VERSION, fingerprint) +
                    values.map { encoder.encodeToString(it.toByteArray(StandardCharsets.UTF_8)) }
            ).joinToString(SEPARATOR.toString())
        check(text.length <= PageCursor.MAX_LENGTH) {
            "Cursor of ${text.length} characters is longer than ${PageCursor.MAX_LENGTH}: sort keys must be short"
        }
        return PageCursor.of(text)
    }

    /**
     * The [size] sort values in [cursor] if it was made with [fingerprint]; otherwise throws
     * [InvalidPageRequestException] (`paging.cursor-invalid`).
     */
    fun decode(
        cursor: PageCursor,
        fingerprint: String,
        size: Int,
    ): List<String> {
        val parts = cursor.value.split(SEPARATOR)
        if (parts.size != size + 2 || parts[0] != VERSION || parts[1] != fingerprint) {
            throw InvalidPageRequestException.cursor()
        }
        return parts.drop(2).map(::decodeValue)
    }

    internal fun looksLikeCursor(value: String): Boolean =
        value.length <= PageCursor.MAX_LENGTH &&
            value.startsWith("$VERSION$SEPARATOR") &&
            CURSOR_CHARACTERS.matches(value)

    private fun decodeValue(part: String): String = decodeOrNull(part) ?: throw InvalidPageRequestException.cursor()

    /** Only the one form this codec writes: no padding, no other bit patterns for the same bytes, valid UTF-8. */
    private fun decodeOrNull(part: String): String? =
        base64OrNull(part)
            ?.takeIf { encoder.encodeToString(it) == part }
            ?.let(::utf8OrNull)

    private fun base64OrNull(part: String): ByteArray? =
        try {
            decoder.decode(part)
        } catch (_: IllegalArgumentException) {
            null
        }

    private fun utf8OrNull(bytes: ByteArray): String? =
        try {
            StandardCharsets.UTF_8
                .newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes))
                .toString()
        } catch (_: CharacterCodingException) {
            null
        }
}
