package io.projectmagnest.core.storage.adapter.inbound.facade

import io.projectmagnest.core.storage.api.CompressionOutcome
import io.projectmagnest.core.storage.api.CompressionSettings
import io.projectmagnest.core.storage.api.ConversionFormat
import io.projectmagnest.core.storage.api.FileContent
import io.projectmagnest.core.storage.api.FileVariant
import io.projectmagnest.core.storage.api.StoredFileId
import io.projectmagnest.core.storage.api.StoredFiles
import io.projectmagnest.core.storage.application.usecase.CleanUpStorageUseCase
import io.projectmagnest.core.storage.application.usecase.CompressStoredImageUseCase
import io.projectmagnest.core.storage.application.usecase.StoredFilesUseCase
import io.projectmagnest.core.storage.domain.Compression
import java.io.OutputStream

/** [StoredFiles] for other contexts. */
class StoredFilesAdapter(
    private val files: StoredFilesUseCase,
    private val compress: CompressStoredImageUseCase,
    private val cleanUp: CleanUpStorageUseCase,
) : StoredFiles {
    override fun compress(
        id: StoredFileId,
        settings: CompressionSettings,
    ): CompressionOutcome = compress.execute(id, settings)

    override fun releaseReplaced(id: StoredFileId): Long = cleanUp.releaseReplaced(id)

    override fun estimateCompressedSize(
        width: Int,
        height: Int,
        settings: CompressionSettings,
    ): Long = Compression.estimateSize(width, height, settings)

    override fun compressed(ids: Collection<StoredFileId>): Set<StoredFileId> = files.compressed(ids)

    override fun findByFingerprint(sha256: String): Set<StoredFileId> = files.findByFingerprint(sha256)

    override fun open(
        id: StoredFileId,
        variant: FileVariant,
    ): FileContent? = files.open(id, variant)

    override fun convert(
        id: StoredFileId,
        format: ConversionFormat,
        output: OutputStream,
    ) = files.convert(id, format, output)
}
