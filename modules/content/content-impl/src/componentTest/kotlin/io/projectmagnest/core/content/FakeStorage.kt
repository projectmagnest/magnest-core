package io.projectmagnest.core.content

import io.projectmagnest.core.storage.api.CompressionDetails
import io.projectmagnest.core.storage.api.CompressionOutcome
import io.projectmagnest.core.storage.api.CompressionSettings
import io.projectmagnest.core.storage.api.ConversionFormat
import io.projectmagnest.core.storage.api.DiskFullException
import io.projectmagnest.core.storage.api.DiskSpace
import io.projectmagnest.core.storage.api.DiskState
import io.projectmagnest.core.storage.api.DiskStatus
import io.projectmagnest.core.storage.api.FileContent
import io.projectmagnest.core.storage.api.FileRelease
import io.projectmagnest.core.storage.api.FileUsage
import io.projectmagnest.core.storage.api.FileVariant
import io.projectmagnest.core.storage.api.ImageFormat
import io.projectmagnest.core.storage.api.ImageRejectedException
import io.projectmagnest.core.storage.api.ImageRejection
import io.projectmagnest.core.storage.api.ImageUploads
import io.projectmagnest.core.storage.api.ReceivedImage
import io.projectmagnest.core.storage.api.SaveMode
import io.projectmagnest.core.storage.api.StoredFileId
import io.projectmagnest.core.storage.api.StoredFiles
import io.projectmagnest.core.storage.api.StoredImage
import io.projectmagnest.core.storage.api.UploadLimits
import org.springframework.beans.factory.ObjectProvider
import org.springframework.stereotype.Component
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * The storage context is not on the classpath of content's component tests. Files are any bytes: one starting with
 * `GIF` is an animated GIF, `reject:<reason>` is refused with that [ImageRejection]; everything else is a still
 * 4000 × 3000 JPEG. Like storage, the same bytes are stored once; compressed files are WebP, a tenth of the size, and
 * keep the fingerprint of the upload. A file starting with [notSmaller] does not get smaller.
 */
@Component
class FakeStorage(
    private val usage: ObjectProvider<FileUsage>,
) : ImageUploads,
    StoredFiles,
    DiskSpace,
    FileRelease {
    /** What [status] answers; [DiskState.FULL] also makes [receive] refuse. */
    var disk = ROOMY

    private val received = ConcurrentHashMap<UUID, ByteArray>()
    val stored = ConcurrentHashMap<StoredFileId, Pair<StoredImage, ByteArray>>()

    override fun limits() = UploadLimits(35_000_000, 100_000_000)

    override fun status() = disk

    override fun receive(input: InputStream): ReceivedImage {
        if (disk.state == DiskState.FULL) throw DiskFullException()
        val bytes = input.readAllBytes()
        val text = String(bytes)
        if (text.startsWith(
                "reject:",
            )
        ) {
            throw ImageRejectedException(ImageRejection.valueOf(text.removePrefix("reject:")))
        }
        val token = UUID.randomUUID()
        received[token] = bytes
        val gif = text.startsWith("GIF")
        return ReceivedImage(
            token,
            sha256(bytes),
            bytes.size.toLong(),
            if (gif) ImageFormat.GIF else ImageFormat.JPEG,
            4000,
            3000,
            gif,
        )
    }

    override fun store(
        image: ReceivedImage,
        mode: SaveMode,
        settings: CompressionSettings,
    ): StoredImage {
        val bytes = received.remove(image.token) ?: error("Not received")
        val compress = mode == SaveMode.COMPRESSED && !image.animated
        lastSettings = settings
        if (!compress) return put(bytes, image.sha256, image.format, image.width, image.height, image.animated, null)
        val (width, height) = fit(image.width, image.height, settings)
        val details = CompressionDetails(settings.maxSide, settings.quality, image.width, image.height, image.size)
        return put(compressed(bytes, settings), image.sha256, ImageFormat.WEBP, width, height, false, details)
    }

    /** The settings of the last [store]. */
    var lastSettings: CompressionSettings? = null

    /** Files whose content starts with this are not made smaller by compressing. */
    val notSmaller = "not-smaller"

    /** Makes every [compress] fail like an unreadable file. */
    var unreadable = false

    /** Files whose content starts with this cannot be read when they are compressed. */
    val brokenOnCompress = "broken"

    override fun compress(
        id: StoredFileId,
        settings: CompressionSettings,
    ): CompressionOutcome {
        if (unreadable) throw ImageRejectedException(ImageRejection.UNREADABLE)
        val (original, bytes) = stored[id] ?: throw ImageRejectedException(ImageRejection.UNREADABLE)
        if (original.animated) return CompressionOutcome.Animated
        if (String(bytes).startsWith(notSmaller)) return CompressionOutcome.NotSmaller
        if (String(bytes).startsWith(brokenOnCompress)) throw ImageRejectedException(ImageRejection.UNREADABLE)
        val (width, height) = fit(original.width, original.height, settings)
        val details =
            CompressionDetails(settings.maxSide, settings.quality, original.width, original.height, original.size)
        val image =
            put(compressed(bytes, settings), original.uploadSha256, ImageFormat.WEBP, width, height, false, details)
        return CompressionOutcome.Compressed(image)
    }

    override fun releaseReplaced(id: StoredFileId): Long {
        releaseRequests += id
        val file = stored[id] ?: return 0
        if (id in usage.getObject().inUse(listOf(id))) return 0
        stored.remove(id)
        return file.first.size
    }

    override fun estimateCompressedSize(
        width: Int,
        height: Int,
        settings: CompressionSettings,
    ): Long = fit(width, height, settings).let { (w, h) -> w.toLong() * h / 4 }

    override fun compressed(ids: Collection<StoredFileId>): Set<StoredFileId> =
        ids.filter { id -> stored[id]?.first?.let { it.sha256 != it.uploadSha256 } == true }.toSet()

    /** A compressed file is a tenth of the original, at least 10 bytes, marked with its settings. */
    private fun compressed(
        bytes: ByteArray,
        settings: CompressionSettings,
    ): ByteArray =
        "webp:${settings.maxSide}:${settings.quality}:".toByteArray() + bytes.copyOf(maxOf(10, bytes.size / 10))

    private fun fit(
        width: Int,
        height: Int,
        settings: CompressionSettings,
    ): Pair<Int, Int> {
        val scale = minOf(1.0, settings.maxSide.toDouble() / maxOf(width, height))
        return (width * scale).toInt() to (height * scale).toInt()
    }

    @Suppress("LongParameterList")
    private fun put(
        content: ByteArray,
        uploadSha256: String,
        format: ImageFormat,
        width: Int,
        height: Int,
        animated: Boolean,
        compression: CompressionDetails?,
    ): StoredImage {
        val sha = sha256(content)
        stored.values.firstOrNull { it.first.sha256 == sha }?.let { return it.first.copy(compression = compression) }
        val file =
            StoredImage(
                id = StoredFileId(UUID.randomUUID()),
                sha256 = sha,
                uploadSha256 = uploadSha256,
                size = content.size.toLong(),
                format = format,
                width = width,
                height = height,
                animated = animated,
                animatedPreview = animated,
                compression = compression,
            )
        stored[file.id] = file to content
        return file
    }

    override fun discard(image: ReceivedImage) {
        received.remove(image.token)
    }

    fun receivedCount() = received.size

    /** Every file content asked to release, in order. */
    val releaseRequests = mutableListOf<StoredFileId>()

    /** Like storage: removes the files no item uses any more (asked through content's [FileUsage]). */
    override fun releaseIfUnused(ids: Collection<StoredFileId>): Int {
        releaseRequests += ids
        val used = usage.getObject().inUse(ids)
        return ids.filterNot { it in used }.count { stored.remove(it) != null }
    }

    override fun findByFingerprint(sha256: String): Set<StoredFileId> =
        stored.values
            .filter { it.first.sha256 == sha256 || it.first.uploadSha256 == sha256 }
            .map { it.first.id }
            .toSet()

    override fun open(
        id: StoredFileId,
        variant: FileVariant,
    ): FileContent? {
        val (image, bytes) = stored[id] ?: return null
        val content =
            when (variant) {
                FileVariant.STORED -> bytes
                FileVariant.ANIMATED -> if (image.animatedPreview) "animated-preview".toByteArray() else null
                else -> "${variant.name.lowercase()}-preview".toByteArray()
            } ?: return null
        val mimeType = if (variant == FileVariant.STORED) image.format.mimeType else "image/webp"
        return FileContent(content.size.toLong(), mimeType) { content.inputStream() }
    }

    override fun convert(
        id: StoredFileId,
        format: ConversionFormat,
        output: OutputStream,
    ) {
        stored[id] ?: error("No file $id")
        output.write("converted-${format.extension}".toByteArray())
    }

    fun clear() {
        received.clear()
        stored.clear()
        releaseRequests.clear()
        disk = ROOMY
        lastSettings = null
        unreadable = false
    }

    private fun sha256(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).toHexString()

    companion object {
        val ROOMY = DiskStatus(DiskState.OK, 1_500_000_000_000, 2_000_000_000_000)
    }
}
