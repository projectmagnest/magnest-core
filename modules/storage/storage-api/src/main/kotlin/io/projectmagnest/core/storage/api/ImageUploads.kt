package io.projectmagnest.core.storage.api

import java.io.InputStream
import java.util.UUID

/**
 * Saving an uploaded image, in two steps so that the caller can decide in between (duplicates, CORE-IMG-7):
 * [receive] checks the file and keeps it in a temporary place, then either [store] or [discard].
 */
interface ImageUploads {
    /** The limits [receive] applies, as they are set now. */
    fun limits(): UploadLimits

    /**
     * Reads [input] to its end into a temporary file and checks it: free disk space, size limit, format by content,
     * pixel limit from the header (before anything is unpacked) and that it can be read.
     *
     * @throws ImageRejectedException when the file cannot be saved
     * @throws DiskFullException when the disk is (nearly) full
     */
    fun receive(input: InputStream): ReceivedImage

    /**
     * Turns a received image into a stored file with its previews, compressing it with [settings] if [mode] asks for
     * it. A file with exactly the same content that is already stored is reused. The received image is gone
     * afterwards.
     *
     * @throws ImageRejectedException when the image cannot be processed after all ([ImageRejection.UNREADABLE])
     */
    fun store(
        image: ReceivedImage,
        mode: SaveMode,
        settings: CompressionSettings,
    ): StoredImage

    /** Throws a received image away (a held-back duplicate). Does nothing if it is already gone. */
    fun discard(image: ReceivedImage)
}

/**
 * A checked upload waiting for [ImageUploads.store] or [ImageUploads.discard].
 *
 * @property sha256 fingerprint of the uploaded bytes, lowercase hex
 * @property width width as the image is shown (camera rotation applied)
 * @property height height as the image is shown
 */
data class ReceivedImage(
    val token: UUID,
    val sha256: String,
    val size: Long,
    val format: ImageFormat,
    val width: Int,
    val height: Int,
    val animated: Boolean,
)

/**
 * A saved file, as it is stored (a compressed image describes the compressed file, CORE-ITEM-5).
 *
 * @property uploadSha256 fingerprint of the file before compression (equal to [sha256] for originals)
 * @property animatedPreview there is a [FileVariant.ANIMATED] preview (animated GIF and WebP, CORE-IMG-9)
 * @property compression how it was compressed; `null` when the file is the original as uploaded
 */
data class StoredImage(
    val id: StoredFileId,
    val sha256: String,
    val uploadSha256: String,
    val size: Long,
    val format: ImageFormat,
    val width: Int,
    val height: Int,
    val animated: Boolean,
    val animatedPreview: Boolean,
    val compression: CompressionDetails? = null,
)
