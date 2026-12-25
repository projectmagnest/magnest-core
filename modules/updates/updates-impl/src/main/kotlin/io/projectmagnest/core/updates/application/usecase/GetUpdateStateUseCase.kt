package io.projectmagnest.core.updates.application.usecase

import io.projectmagnest.core.updates.application.port.ChangeGate
import io.projectmagnest.core.updates.application.port.UpdateRuns

/** Whether Magnest is being updated, for everyone's web app (CORE-UPD-5). */
class GetUpdateStateUseCase(
    private val repository: UpdateRuns,
    private val gate: ChangeGate,
) {
    fun updating(): Boolean = gate.changesRefused() || repository.unfinishedRun() != null
}
