package io.projectmagnest.core.content.application.usecase

import io.projectmagnest.core.content.application.port.CompressionRunRepository
import io.projectmagnest.core.content.domain.RunItemState
import io.projectmagnest.core.storage.api.DiskFullException
import io.projectmagnest.core.storage.api.ImageRejectedException
import org.slf4j.LoggerFactory
import java.time.Clock
import java.util.UUID

/**
 * Works through a run one image at a time (CORE-COMP-4), each with [CompressImageUseCase.attempt], on the same limited
 * processing threads as saving. Each image is recorded as soon as it is done, so that a restart goes on with the next
 * one. A file that cannot be read counts as failed and the run goes on; a full disk fails the images left, because
 * nothing more can be written.
 */
class RunCompressionUseCase(
    private val runs: CompressionRunRepository,
    private val compress: CompressImageUseCase,
    private val clock: Clock,
) {
    fun execute(id: UUID) {
        val owner = runs.ownerOfRunning(id) ?: return
        while (true) {
            val item = runs.nextPending(id) ?: break
            val (state, freed) = attempt(owner, item)
            runs.record(id, item, state, freed)
        }
        runs.finishIfDone(id, clock.instant())
    }

    /** The runs that a restart interrupted. */
    fun interrupted(): List<UUID> = runs.running()

    private fun attempt(
        owner: UUID,
        item: UUID,
    ): Pair<RunItemState, Long> =
        try {
            when (val result = compress.attempt(owner, item)) {
                is CompressionAttemptResult.Compressed -> RunItemState.COMPRESSED to result.freedBytes
                else -> RunItemState.SKIPPED to 0L
            }
        } catch (_: ImageRejectedException) {
            RunItemState.FAILED to 0L
        } catch (_: DiskFullException) {
            RunItemState.FAILED to 0L
        } catch (
            @Suppress("TooGenericExceptionCaught") e: RuntimeException,
        ) {
            // One broken image never stops the others; the reason is for the admin.
            log.warn("Compressing item {} failed", item, e)
            RunItemState.FAILED to 0L
        }

    private companion object {
        val log = LoggerFactory.getLogger(RunCompressionUseCase::class.java)
    }
}
