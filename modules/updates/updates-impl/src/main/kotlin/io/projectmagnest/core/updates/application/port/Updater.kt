package io.projectmagnest.core.updates.application.port

import io.projectmagnest.core.updates.domain.UpdaterStatus
import java.util.UUID

/** The updater container (updater/docs): the only one with access to Docker. */
interface Updater {
    /** Whether it is installed and answers; null when not. */
    fun status(): UpdaterStatus?

    /** Asks it to download [version]. Throws [UpdaterRefusedException] or [UpdaterUnreachableException]. */
    fun download(
        runId: UUID,
        version: String,
    )

    /** Asks it to switch to [version] after the copy [copyId] was made. Throws like [download]. */
    fun switchTo(
        runId: UUID,
        version: String,
        copyId: String,
    )
}
