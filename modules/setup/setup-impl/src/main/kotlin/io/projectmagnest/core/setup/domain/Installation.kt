package io.projectmagnest.core.setup.domain

import java.time.Instant
import java.util.UUID

/**
 * This server installation. There is exactly one; it is recorded on the very first start.
 *
 * @property setupCompletedAt when the first admin was created. From then on the setup page is closed for good
 *   (CORE-START-5).
 * @property secretKeyCheck recognises the server's secret key (CORE-START-1); `null` only for installations recorded
 *   before it existed, until their next start.
 * @property identityPublicKey the public half of the server's identity (EXT-CONN-4), raw 32 bytes; `null` only for
 *   installations recorded before it existed, until their next start.
 */
data class Installation(
    val id: UUID,
    val firstStartedAt: Instant,
    val setupCompletedAt: Instant? = null,
    val secretKeyCheck: SecretKeyCheck? = null,
    val identityPublicKey: ByteArray? = null,
) {
    val isSetupOpen: Boolean get() = setupCompletedAt == null
}
