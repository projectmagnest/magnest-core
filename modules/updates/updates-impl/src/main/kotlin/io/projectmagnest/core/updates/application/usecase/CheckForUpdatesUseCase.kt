package io.projectmagnest.core.updates.application.usecase

import io.projectmagnest.core.updates.application.port.ReleaseSource
import io.projectmagnest.core.updates.application.port.UpdateChecks
import io.projectmagnest.core.updates.domain.ReleaseSourceUnavailableException
import io.projectmagnest.core.updates.domain.Version
import org.slf4j.LoggerFactory
import java.time.Clock

/**
 * Asks GitHub for the list of releases (CORE-UPD-1, 2): once a day while the check is on, or at once with "Check
 * now". The request is an ordinary one for a public list; nothing about the server is sent. A failure is recorded
 * for Admin › Updates and logged, never shown in a banner. A development build never checks.
 */
class CheckForUpdatesUseCase(
    private val source: ReleaseSource,
    private val repository: UpdateChecks,
    private val clock: Clock,
    private val serverVersion: String,
) {
    /** [now] true for "Check now"; otherwise only when the daily check is due. Returns true when it asked. */
    fun execute(now: Boolean): Boolean {
        val at = clock.instant()
        val asks = Version.parseOrNull(serverVersion) != null && (now || repository.checkState().isDue(at))
        if (asks) {
            try {
                repository.recordCheck(at, source.published())
            } catch (e: ReleaseSourceUnavailableException) {
                log.warn("Could not check for new versions of Magnest: {}", e.message)
                repository.recordFailedCheck(at)
            }
        }
        return asks
    }

    private companion object {
        private val log = LoggerFactory.getLogger(CheckForUpdatesUseCase::class.java)
    }
}
