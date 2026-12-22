package io.projectmagnest.core.storage.application.usecase

import io.projectmagnest.core.storage.api.ConversionFormat
import io.projectmagnest.core.storage.api.FileVariant
import io.projectmagnest.core.storage.api.ImageFormat
import io.projectmagnest.core.storage.api.StoredFileId
import io.projectmagnest.core.storage.application.port.ImageProcessor
import io.projectmagnest.core.storage.application.port.ProcessingSlots
import io.projectmagnest.core.storage.application.port.StoredFileRepository
import io.projectmagnest.core.storage.domain.ImageHeader
import io.projectmagnest.core.storage.domain.StoredFile
import io.projectmagnest.core.storage.domain.UnreadableImageException
import java.io.OutputStream
import java.nio.file.Files
import java.nio.file.Path
import java.time.Instant

/** Runs work on the calling thread. */
object DirectSlots : ProcessingSlots {
    override fun <T> run(work: () -> T): T = work()
}

/**
 * Pretends to process images: the header is [header], "compressing" writes [compressedBytes] bytes, previews are
 * small files. [unreadable] makes every method fail like a broken file.
 */
class FakeImageProcessor(
    var header: ImageHeader = ImageHeader(width = 60, height = 40),
    var compressedBytes: Int = 10,
    var unreadable: Boolean = false,
) : ImageProcessor {
    val previews = mutableListOf<FileVariant>()
    var compressions = 0

    /** Box and quality of the last compression. */
    var lastCompression: Triple<Int, Int, Int>? = null

    override fun inspect(
        file: Path,
        format: ImageFormat,
    ): ImageHeader {
        failIfUnreadable()
        return header
    }

    override fun compress(
        source: Path,
        target: Path,
        width: Int,
        height: Int,
        quality: Int,
    ): Pair<Int, Int> {
        failIfUnreadable()
        compressions++
        lastCompression = Triple(width, height, quality)
        Files.write(target, ByteArray(compressedBytes) { quality.toByte() })
        return width to height
    }

    override fun preview(
        source: Path,
        variant: FileVariant,
        width: Int,
        target: Path,
    ) {
        failIfUnreadable()
        previews += variant
        Files.writeString(target, "preview $variant")
    }

    override fun convert(
        source: Path,
        format: ConversionFormat,
        output: OutputStream,
    ) {
        output.write(format.name.toByteArray())
    }

    private fun failIfUnreadable() {
        if (unreadable) throw UnreadableImageException("broken")
    }
}

class InMemoryStoredFileRepository : StoredFileRepository {
    val rows = linkedMapOf<StoredFileId, StoredFile>()

    /** Set to simulate another upload that stored the same content between the check and the insert. */
    var concurrentInsert: StoredFile? = null

    override fun find(id: StoredFileId) = rows[id]

    override fun findBySha256(sha256: String) = rows.values.firstOrNull { it.sha256 == sha256 }

    override fun findByFingerprint(sha256: String) =
        rows.values
            .filter { it.sha256 == sha256 || it.uploadSha256 == sha256 }
            .map { it.id }
            .toSet()

    override fun insert(file: StoredFile): Boolean {
        concurrentInsert?.let {
            rows[it.id] = it
            concurrentInsert = null
        }
        if (findBySha256(file.sha256) != null) return false
        rows[file.id] = file
        return true
    }

    override fun claim(
        id: StoredFileId,
        at: Instant,
    ) {
        rows.computeIfPresent(id) { _, file -> file.copy(claimedAt = at) }
    }

    override fun claimedBefore(
        before: Instant,
        after: StoredFileId?,
        limit: Int,
    ) = rows.values
        .filter { it.claimedAt.isBefore(before) }
        .map { it.id }
        .sortedBy { it.value }
        .filter { after == null || it.value > after.value }
        .take(limit)

    override fun deleteIfClaimedBefore(
        id: StoredFileId,
        before: Instant,
    ): Boolean {
        val unclaimed = rows[id]?.claimedAt?.isBefore(before) == true
        if (unclaimed) rows.remove(id)
        return unclaimed
    }

    override fun existing(ids: Collection<StoredFileId>) = ids.filter { it in rows }.toSet()

    override fun compressed(ids: Collection<StoredFileId>) =
        ids.filter { id -> rows[id]?.let { it.sha256 != it.uploadSha256 } == true }.toSet()
}

/** The PRD's default settings for compressed images. */
val SETTINGS =
    io.projectmagnest.core.storage.api
        .CompressionSettings(1024, 95)

/** Bytes that start like a JPEG; the fake processor does the rest. */
fun jpegBytes(size: Int = 100): ByteArray =
    ByteArray(size) { 1 }.also {
        it[0] = 0xFF.toByte()
        it[1] = 0xD8.toByte()
        it[2] = 0xFF.toByte()
    }
