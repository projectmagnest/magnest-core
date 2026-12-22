package io.projectmagnest.core.content.adapter.inbound.rest

import io.projectmagnest.core.content.application.usecase.CompressImageUseCase
import io.projectmagnest.core.content.application.usecase.CompressionChoicesUseCase
import io.projectmagnest.core.content.application.usecase.CompressionRunsUseCase
import io.projectmagnest.core.content.application.usecase.ItemsUseCase
import io.projectmagnest.core.content.domain.CompressionRun
import io.projectmagnest.core.openapi.content.api.CompressionApi
import io.projectmagnest.core.openapi.content.model.CompressionEstimate
import io.projectmagnest.core.openapi.content.model.CompressionResult
import io.projectmagnest.core.openapi.content.model.CompressionRunList
import io.projectmagnest.core.openapi.content.model.CompressionSettings
import io.projectmagnest.core.openapi.content.model.ItemIds
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.RestController
import java.util.UUID
import io.projectmagnest.core.openapi.content.model.CompressionRun as ApiCompressionRun

/** Compressing saved images, one or several (CORE-COMP-2, 3, 4); only the user's own. */
@RestController
class CompressionController(
    private val compress: CompressImageUseCase,
    private val choices: CompressionChoicesUseCase,
    private val runs: CompressionRunsUseCase,
    private val items: ItemsUseCase,
) : CompressionApi {
    override fun keepOriginal(itemId: UUID): ResponseEntity<Unit> {
        choices.keepOriginal(currentOwner(), itemId)
        return ResponseEntity.noContent().build()
    }

    override fun compressItem(itemId: UUID): ResponseEntity<CompressionResult> {
        val owner = currentOwner()
        val result = compress.execute(owner, itemId)
        val detail = items.get(owner, itemId, null)
        return ResponseEntity.ok(CompressionResult(item = detail.toApi(), freedBytes = result.freedBytes))
    }

    override fun estimateCompression(itemIds: ItemIds): ResponseEntity<CompressionEstimate> {
        val estimate = choices.estimate(currentOwner(), itemIds.itemIds)
        return ResponseEntity.ok(
            CompressionEstimate(
                toCompress = estimate.toCompress,
                alreadyCompressed = estimate.alreadyCompressed,
                animated = estimate.animated,
                estimatedFreedBytes = estimate.estimatedFreedBytes,
                sharedFiles = estimate.sharedFiles,
                compression = CompressionSettings(estimate.maxSide, estimate.quality),
            ),
        )
    }

    override fun startCompressionRun(itemIds: ItemIds): ResponseEntity<ApiCompressionRun> =
        ResponseEntity.status(HttpStatus.ACCEPTED).body(runs.start(currentOwner(), itemIds.itemIds).toApi())

    override fun getCompressionRun(runId: UUID): ResponseEntity<ApiCompressionRun> =
        ResponseEntity.ok(runs.get(currentOwner(), runId).toApi())

    override fun listOpenCompressionRuns(): ResponseEntity<CompressionRunList> =
        ResponseEntity.ok(CompressionRunList(items = runs.open(currentOwner()).map { it.toApi() }))

    override fun markCompressionRunSeen(runId: UUID): ResponseEntity<Unit> {
        runs.seen(currentOwner(), runId)
        return ResponseEntity.noContent().build()
    }

    private fun CompressionRun.toApi() =
        ApiCompressionRun(
            id = id,
            state = if (finishedAt == null) ApiCompressionRun.State.RUNNING else ApiCompressionRun.State.FINISHED,
            total = total,
            compressed = compressed,
            skipped = skipped,
            failed = failed,
            freedBytes = freedBytes,
            startedAt = startedAt.toApi(),
            finishedAt = finishedAt?.toApi(),
        )
}
