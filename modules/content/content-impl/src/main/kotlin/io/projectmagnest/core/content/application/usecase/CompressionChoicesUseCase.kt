package io.projectmagnest.core.content.application.usecase

import io.projectmagnest.core.content.application.port.CompressionRepository
import io.projectmagnest.core.content.application.port.SaveSettingsSource
import io.projectmagnest.core.content.domain.CompressionRules
import io.projectmagnest.core.content.domain.ItemNotFoundException
import io.projectmagnest.core.content.domain.ItemSelection
import io.projectmagnest.core.storage.api.CompressionSettings
import io.projectmagnest.core.storage.api.StoredFiles
import java.util.UUID

/** "Keep original" (CORE-COMP-2) and what compressing would do, for the confirmations (CORE-COMP-3, 4). */
class CompressionChoicesUseCase(
    private val compression: CompressionRepository,
    private val files: StoredFiles,
    private val settings: SaveSettingsSource,
) {
    fun keepOriginal(
        owner: UUID,
        id: UUID,
    ) {
        if (!compression.keepOriginal(owner, id)) throw ItemNotFoundException()
    }

    /**
     * Counts the owner's images among [ids] (not in the trash): originals to compress, those skipped, and about how
     * much space it frees. Only files nothing else uses count; files that would not get smaller are found only while
     * compressing.
     */
    fun estimate(
        owner: UUID,
        ids: Collection<UUID>,
    ): CompressionEstimateResult {
        val images = compression.imagesOf(owner, ItemSelection.of(ids))
        val own = settings.of(owner)
        val compressionSettings = CompressionSettings(own.maxSide, own.quality)
        val originals = images.filter { CompressionRules.canCompress(it.file) }
        val shared = compression.sharedFiles(originals.map { it.file.fileId }.toSet())
        val freed =
            originals.sumOf { image ->
                val file = image.file
                val estimated = files.estimateCompressedSize(file.width, file.height, compressionSettings)
                CompressionRules.freedEstimate(file.size, estimated, file.fileId in shared)
            }
        return CompressionEstimateResult(
            toCompress = originals.size,
            alreadyCompressed = images.count { !it.file.animated && it.file.compression != null },
            animated = images.count { it.file.animated },
            estimatedFreedBytes = freed,
            sharedFiles = originals.count { it.file.fileId in shared },
            maxSide = own.maxSide,
            quality = own.quality,
        )
    }
}

data class CompressionEstimateResult(
    val toCompress: Int,
    val alreadyCompressed: Int,
    val animated: Int,
    val estimatedFreedBytes: Long,
    val sharedFiles: Int,
    val maxSide: Int,
    val quality: Int,
)
