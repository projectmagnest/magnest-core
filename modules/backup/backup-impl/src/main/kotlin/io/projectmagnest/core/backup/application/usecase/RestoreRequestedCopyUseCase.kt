package io.projectmagnest.core.backup.application.usecase

import io.projectmagnest.core.backup.application.port.CopyStore
import io.projectmagnest.core.backup.application.port.DataFolder
import io.projectmagnest.core.backup.application.port.DatabaseCopier
import io.projectmagnest.core.backup.domain.CopyManifest
import io.projectmagnest.core.backup.domain.RestoreRefusedException
import io.projectmagnest.core.backup.domain.RestoreRefusedException.Reason
import io.projectmagnest.core.backup.domain.RestoreRequest
import org.slf4j.LoggerFactory
import java.io.IOException

/**
 * On start, puts back the copy the updater asked for (CORE-UPD-6, 8): first the database (replaced in one
 * transaction), then the files of the data folder. The request is removed only afterwards, so an interrupted restore
 * runs again from the beginning on the next start. Only the version that made a copy puts it back.
 */
class RestoreRequestedCopyUseCase(
    private val database: DatabaseCopier,
    private val dataFolder: DataFolder,
    private val store: CopyStore,
    private val serverVersion: String,
) {
    fun execute(): CopyManifest? {
        val request = store.restoreRequest() ?: return null
        val id = request.copyId
        val manifest = usableCopy(request)
        log.warn("The updater asked to go back: putting back the copy before the update {}", id)
        try {
            store.open(id, CopyManifest.DATABASE).use(database::replaceWith)
            store.open(id, CopyManifest.DATA_FOLDER).use(dataFolder::restore)
        } catch (e: IOException) {
            throw RestoreRefusedException(Reason.RESTORE_FAILED, id.value, "Putting back the copy $id failed.", e)
        }
        store.removeRestoreRequest()
        log.warn("Put back the copy before the update {}: the database and the keys are as they were", id)
        return manifest
    }

    /** The requested copy, if it is complete, intact and made by this version. */
    private fun usableCopy(request: RestoreRequest): CopyManifest {
        val id = request.copyId
        val manifest = store.manifest(id)
        val refusal =
            when {
                manifest == null -> {
                    Reason.COPY_MISSING to "The copy $id to put back is missing."
                }

                manifest.version != serverVersion || request.version != serverVersion -> {
                    Reason.OTHER_VERSION to
                        "The copy $id was made by Magnest ${manifest.version}; this is Magnest $serverVersion."
                }

                !store.isIntact(manifest) -> {
                    Reason.COPY_DAMAGED to "The copy $id is damaged."
                }

                else -> {
                    null
                }
            }
        if (refusal != null) throw RestoreRefusedException(refusal.first, id.value, refusal.second)
        return checkNotNull(manifest)
    }

    private companion object {
        private val log = LoggerFactory.getLogger(RestoreRequestedCopyUseCase::class.java)
    }
}
