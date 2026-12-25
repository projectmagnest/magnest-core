package io.projectmagnest.core.updates.adapter.outbound.backup

import io.projectmagnest.core.backup.api.UpdateCopies
import io.projectmagnest.core.backup.api.UpdateCopyFailedException
import io.projectmagnest.core.updates.application.port.CopyBeforeUpdate
import io.projectmagnest.core.updates.domain.CopyFailedException
import org.springframework.stereotype.Component

/** The copy before an update through the backup context's facade. */
@Component
class BackupFacadeCopyBeforeUpdate(
    private val copies: UpdateCopies,
) : CopyBeforeUpdate {
    override fun make(): String =
        try {
            copies.make().id
        } catch (e: UpdateCopyFailedException) {
            throw CopyFailedException(e.code, e.message ?: e.code, e)
        }
}
