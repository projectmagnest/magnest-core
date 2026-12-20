package io.projectmagnest.core.auth.application.usecase

import io.projectmagnest.core.auth.application.port.WebSessionRepository
import io.projectmagnest.core.auth.domain.BrowserName
import io.projectmagnest.core.auth.domain.DeviceNotFoundException
import org.springframework.transaction.annotation.Transactional
import java.time.Instant
import java.util.UUID

/**
 * Settings › Devices (CORE-AUTH-8): where the user is signed in, and signing out one or all others, at once. Browsers
 * only for now; apps and extensions join with access tokens (CORE-AUTH-7).
 */
open class ManageDevicesUseCase(
    private val sessions: WebSessionRepository,
) {
    @Transactional(readOnly = true)
    open fun list(
        userId: UUID,
        currentSessionId: UUID?,
    ): List<DeviceResult> =
        sessions
            .findByUser(userId)
            .map {
                DeviceResult(
                    it.id,
                    BrowserName.fromUserAgent(it.browser),
                    it.lastUsedAt,
                    it.id == currentSessionId,
                )
            }.sortedWith(compareByDescending<DeviceResult> { it.current }.thenByDescending { it.lastUsedAt })

    /** Another user's device looks the same as one that does not exist. */
    @Transactional
    open fun signOut(
        userId: UUID,
        deviceId: UUID,
    ) {
        if (!sessions.deleteOfUser(deviceId, userId)) throw DeviceNotFoundException()
    }

    @Transactional
    open fun signOutOthers(
        userId: UUID,
        currentSessionId: UUID?,
    ) {
        sessions.deleteByUserExcept(userId, keep = currentSessionId)
    }
}

data class DeviceResult(
    val id: UUID,
    val name: BrowserName,
    val lastUsedAt: Instant,
    val current: Boolean,
)
