package io.projectmagnest.core.setup.domain

import java.time.Instant
import java.util.UUID

/**
 * This server installation. There is exactly one; it is recorded on the very first start.
 *
 * @property setupCompletedAt when the first admin was created. From then on the setup page is closed for good
 *   (CORE-START-5).
 */
data class Installation(
    val id: UUID,
    val firstStartedAt: Instant,
    val setupCompletedAt: Instant? = null,
) {
    val isSetupOpen: Boolean get() = setupCompletedAt == null
}
