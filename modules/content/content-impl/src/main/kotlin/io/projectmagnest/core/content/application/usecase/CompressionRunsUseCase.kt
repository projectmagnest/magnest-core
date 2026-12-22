package io.projectmagnest.core.content.application.usecase

import io.projectmagnest.core.content.application.port.CompressionRepository
import io.projectmagnest.core.content.application.port.CompressionRunLauncher
import io.projectmagnest.core.content.application.port.CompressionRunRepository
import io.projectmagnest.core.content.domain.CompressionRun
import io.projectmagnest.core.content.domain.CompressionRunNotFoundException
import io.projectmagnest.core.content.domain.ItemSelection
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.temporal.ChronoUnit
import java.util.UUID

/**
 * Compressing several images in the background (CORE-COMP-4): starting a run, how it is going, and the summary at the
 * end, also after the tab was closed. The work itself is [RunCompressionUseCase].
 */
open class CompressionRunsUseCase(
    private val runs: CompressionRunRepository,
    private val compression: CompressionRepository,
    private val launcher: CompressionRunLauncher,
    private val clock: Clock,
    private val newId: () -> UUID = UUID::randomUUID,
) {
    /** Takes the owner's images among [ids] that are not in the trash, in the order they were selected. */
    open fun start(
        owner: UUID,
        ids: Collection<UUID>,
    ): CompressionRun {
        val selection = ItemSelection.of(ids)
        val own = compression.imagesOf(owner, selection).map { it.id }.toSet()
        val id = newId()
        runs.create(id, owner, clock.instant().truncatedTo(ChronoUnit.MICROS), selection.filter { it in own })
        launcher.launch(id)
        return get(owner, id)
    }

    @Transactional(readOnly = true)
    open fun get(
        owner: UUID,
        id: UUID,
    ): CompressionRun = runs.find(owner, id) ?: throw CompressionRunNotFoundException()

    @Transactional(readOnly = true)
    open fun open(owner: UUID): List<CompressionRun> = runs.ofOwner(owner, OPEN_LIMIT)

    /** The summary was shown: a finished run is forgotten; a running one stays. */
    @Transactional
    open fun seen(
        owner: UUID,
        id: UUID,
    ) {
        if (!runs.removeFinished(owner, id)) get(owner, id)
    }

    private companion object {
        const val OPEN_LIMIT = 20
    }
}
