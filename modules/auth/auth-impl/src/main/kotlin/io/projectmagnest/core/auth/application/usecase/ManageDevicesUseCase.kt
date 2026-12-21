package io.projectmagnest.core.auth.application.usecase

import io.projectmagnest.core.auth.application.port.AccessTokenRepository
import io.projectmagnest.core.auth.application.port.WebSessionRepository
import io.projectmagnest.core.auth.domain.AppKind
import io.projectmagnest.core.auth.domain.BrowserName
import io.projectmagnest.core.auth.domain.DeviceKind
import io.projectmagnest.core.auth.domain.DeviceNotFoundException
import org.springframework.transaction.annotation.Transactional
import java.time.Instant
import java.util.UUID

/**
 * Settings › Devices (CORE-AUTH-8): where the user is signed in (browsers, apps and extensions), and signing out one
 * or all others, at once.
 */
open class ManageDevicesUseCase(
    private val sessions: WebSessionRepository,
    private val tokens: AccessTokenRepository,
    private val signOutEverywhere: SignOutEverywhereUseCase,
) {
    /** This browser first, then by last use. */
    @Transactional(readOnly = true)
    open fun list(
        userId: UUID,
        currentSessionId: UUID?,
    ): List<DeviceResult> {
        val browsers =
            sessions.findByUser(userId).map {
                DeviceResult(
                    id = it.id,
                    kind = DeviceKind.BROWSER,
                    name = BrowserName.fromUserAgent(it.browser),
                    appName = null,
                    lastUsedAt = it.lastUsedAt,
                    current = it.id == currentSessionId,
                )
            }
        val apps =
            tokens.findByUser(userId).map {
                DeviceResult(
                    id = it.id,
                    kind = if (it.client.kind == AppKind.EXTENSION) DeviceKind.EXTENSION else DeviceKind.APP,
                    name = BrowserName(null, null),
                    appName = it.appName,
                    lastUsedAt = it.lastUsedAt,
                    current = false,
                )
            }
        return (browsers + apps).sortedWith(
            compareByDescending<DeviceResult> { it.current }.thenByDescending { it.lastUsedAt },
        )
    }

    /** A browser or an app. Another user's device looks the same as one that does not exist. */
    @Transactional
    open fun signOut(
        userId: UUID,
        deviceId: UUID,
    ) {
        val ended = sessions.deleteOfUser(deviceId, userId) || tokens.deleteOfUser(deviceId, userId)
        if (!ended) throw DeviceNotFoundException()
    }

    /** Every other browser and every app and extension. */
    @Transactional
    open fun signOutOthers(
        userId: UUID,
        currentSessionId: UUID?,
    ) {
        signOutEverywhere.signOutOthers(userId, keepSessionId = currentSessionId)
    }
}

data class DeviceResult(
    val id: UUID,
    val kind: DeviceKind,
    /** For a browser. */
    val name: BrowserName,
    /** For an app or extension, e.g. "Magnest for Chrome". */
    val appName: String?,
    val lastUsedAt: Instant,
    val current: Boolean,
)
