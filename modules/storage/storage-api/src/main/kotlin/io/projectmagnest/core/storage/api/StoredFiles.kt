package io.projectmagnest.core.storage.api

import java.io.InputStream
import java.io.OutputStream

/** Reading stored files. Permission checks are the caller's: storage does not know who may see a file. */
interface StoredFiles {
    /** Files whose stored bytes or whose bytes before compression have this SHA-256 (lowercase hex). */
    fun findByFingerprint(sha256: String): Set<StoredFileId>

    /** The stored file or one of its previews, or `null` if it does not exist (e.g. no animated preview). */
    fun open(
        id: StoredFileId,
        variant: FileVariant,
    ): FileContent?

    /**
     * Writes the first frame of the stored image to [output] converted to [format], metadata kept (CORE-ITEM-6).
     * Nothing is stored.
     */
    fun convert(
        id: StoredFileId,
        format: ConversionFormat,
        output: OutputStream,
    )

    /**
     * Writes a compressed version of the stored image [id] as a new stored file with its previews (CORE-COMP-3). The
     * new file keeps the fingerprint of the original upload, so that the duplicate check still finds it
     * (CORE-COMP-5). An identical file that is already stored is reused. The file [id] itself is never changed:
     * once nothing points to it any more, the caller calls [releaseReplaced].
     *
     * @throws ImageRejectedException ([ImageRejection.UNREADABLE]) when the stored file cannot be read
     */
    fun compress(
        id: StoredFileId,
        settings: CompressionSettings,
    ): CompressionOutcome

    /**
     * Removes the file [id] that an image no longer points to after compressing, if nothing else uses it (another
     * item, also of another user, or an upload of the last few minutes). Answers the bytes freed: 0 when it stays.
     */
    fun releaseReplaced(id: StoredFileId): Long

    /** About how large a compressed version of an image of [width] × [height] pixels will be (CORE-COMP-3, 4). */
    fun estimateCompressedSize(
        width: Int,
        height: Int,
        settings: CompressionSettings,
    ): Long

    /** Which of [ids] are compressed: their bytes differ from those uploaded. For images saved before API 1.2.0. */
    fun compressed(ids: Collection<StoredFileId>): Set<StoredFileId>
}

/** Formats a stored image can be converted to for downloading (CORE-ITEM-6). */
enum class ConversionFormat(
    val mimeType: String,
    val extension: String,
) {
    JPEG("image/jpeg", "jpg"),
    PNG("image/png", "png"),
}

/** Content of a stored file or preview. The caller closes the stream. */
class FileContent(
    val size: Long,
    val mimeType: String,
    private val opener: () -> InputStream,
) {
    fun open(): InputStream = opener()
}

/**
 * Which stored files are still used, asked by storage before it removes files (implemented by the context that
 * points to files: content). A file that nothing uses any more is removed a day later at the earliest.
 */
fun interface FileUsage {
    fun inUse(ids: Collection<StoredFileId>): Set<StoredFileId>
}
