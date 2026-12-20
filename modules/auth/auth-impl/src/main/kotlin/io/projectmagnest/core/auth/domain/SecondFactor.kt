package io.projectmagnest.core.auth.domain

import java.time.Instant
import java.util.UUID

/**
 * A user's authenticator app (CORE-AUTH-4). It exists from "start adding" on, but works only once [enabledAt] is set,
 * which happens after the first right code. [lastUsedStep] makes each code work only once (CORE-AUTH-5).
 */
data class SecondFactor(
    val userId: UUID,
    /** The TOTP secret, encrypted with a key derived from the server's secret key. */
    val encryptedSecret: ByteArray,
    val enabledAt: Instant?,
    val lastUsedStep: Long?,
    val createdAt: Instant,
) {
    val enabled: Boolean get() = enabledAt != null

    override fun equals(other: Any?): Boolean =
        other is SecondFactor &&
            userId == other.userId &&
            encryptedSecret.contentEquals(other.encryptedSecret) &&
            enabledAt == other.enabledAt &&
            lastUsedStep == other.lastUsedStep &&
            createdAt == other.createdAt

    override fun hashCode(): Int = userId.hashCode()

    override fun toString(): String = "SecondFactor(userId=$userId, enabledAt=$enabledAt, lastUsedStep=$lastUsedStep)"
}
