package io.projectmagnest.core.content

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
 * 4000 × 3000 JPEG. Like storage, the same bytes are stored once; compressed files are WebP.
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
    ): StoredImage {
        val bytes = received.remove(image.token) ?: error("Not received")
        val compress = mode == SaveMode.COMPRESSED && !image.animated
        val content = if (compress) "webp:".toByteArray() + bytes else bytes
        val sha = sha256(content)
        stored.values.firstOrNull { it.first.sha256 == sha }?.let { return it.first }
        val file =
            StoredImage(
                id = StoredFileId(UUID.randomUUID()),
                sha256 = sha,
                uploadSha256 = image.sha256,
                size = content.size.toLong(),
                format = if (compress) ImageFormat.WEBP else image.format,
                width = if (compress) 2560 else image.width,
                height = if (compress) 1920 else image.height,
                animated = image.animated,
                animatedPreview = image.animated,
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
    }

    private fun sha256(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).toHexString()

    companion object {
        val ROOMY = DiskStatus(DiskState.OK, 1_500_000_000_000, 2_000_000_000_000)
    }
}
