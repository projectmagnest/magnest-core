package io.projectmagnest.core.backup.adapter.inbound.facade

import io.projectmagnest.core.backup.api.RestoreBeforeStart
import io.projectmagnest.core.backup.api.UpdateCopies
import io.projectmagnest.core.backup.api.UpdateCopy
import io.projectmagnest.core.backup.application.port.CopyStore
import io.projectmagnest.core.backup.application.usecase.MakeUpdateCopyUseCase
import io.projectmagnest.core.backup.application.usecase.RestoreRequestedCopyUseCase
import io.projectmagnest.core.backup.domain.CopyManifest

/**
 * The backup context's facades for the copy before an update: making it (updates, the admin command) and putting it
 * back (`:app` on start).
 */
class UpdateCopiesAdapter(
    private val make: MakeUpdateCopyUseCase,
    private val restore: RestoreRequestedCopyUseCase,
    private val store: CopyStore,
) : UpdateCopies,
    RestoreBeforeStart {
    override fun make(): UpdateCopy = make.execute().toApi()

    override fun list(): List<UpdateCopy> = store.complete().map { it.toApi() }

    override fun restoreIfRequested(): UpdateCopy? = restore.execute()?.toApi()

    private fun CopyManifest.toApi() = UpdateCopy(id.value, version, createdAt, databaseUpdate, sizeBytes)
}
