package io.projectmagnest.core.content.application.usecase

import io.projectmagnest.core.content.application.port.CompressionRepository
import io.projectmagnest.core.storage.api.StoredFileId
import io.projectmagnest.core.storage.api.StoredFiles

/**
 * Records how images saved before compression was recorded are stored (CORE-COMP-1): compressed when storage holds
 * other bytes than were uploaded, with the fixed 2560 px / 90 % of that time and no size from before; otherwise the
 * original. Runs once after the start, in batches; nothing to do once every image is known.
 */
class BackfillStorageDetailsUseCase(
    private val compression: CompressionRepository,
    private val files: StoredFiles,
) {
    /** Answers how many images were looked at. */
    fun execute(): Int {
        var done = 0
        while (true) {
            val batch = compression.withUnknownStorage(BATCH)
            if (batch.isEmpty()) return done
            val compressedFiles = files.compressed(batch.values.map(::StoredFileId)).map { it.value }.toSet()
            compression.recordStorage(batch.keys, batch.filterValues { it in compressedFiles }.keys)
            done += batch.size
        }
    }

    private companion object {
        const val BATCH = 500
    }
}
