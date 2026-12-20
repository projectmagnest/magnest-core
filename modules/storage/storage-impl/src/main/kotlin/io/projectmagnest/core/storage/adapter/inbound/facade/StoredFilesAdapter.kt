package io.projectmagnest.core.storage.adapter.inbound.facade

import io.projectmagnest.core.storage.api.ConversionFormat
import io.projectmagnest.core.storage.api.FileContent
import io.projectmagnest.core.storage.api.FileVariant
import io.projectmagnest.core.storage.api.StoredFileId
import io.projectmagnest.core.storage.api.StoredFiles
import io.projectmagnest.core.storage.application.usecase.StoredFilesUseCase
import java.io.OutputStream

/** [StoredFiles] for other contexts. */
class StoredFilesAdapter(
    private val files: StoredFilesUseCase,
) : StoredFiles {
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
