package io.projectmagnest.core.setup.application.usecase

import io.projectmagnest.core.setup.application.port.InstallationRepository
import io.projectmagnest.core.setup.domain.Installation
import java.time.Clock
import java.util.UUID

/** Records the installation on the very first start. Later starts return the existing record. */
class RecordFirstStartUseCase(
    private val repository: InstallationRepository,
    private val clock: Clock,
    private val newId: () -> UUID = UUID::randomUUID,
) {
    fun execute(): Installation =
        repository.find() ?: repository.saveIfAbsent(Installation(id = newId(), firstStartedAt = clock.instant()))
}
