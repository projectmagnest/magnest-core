package io.projectmagnest.core.auth.adapter.inbound.rest

import io.projectmagnest.core.auth.application.usecase.ManageDevicesUseCase
import io.projectmagnest.core.auth.domain.DeviceKind
import io.projectmagnest.core.openapi.auth.api.DevicesApi
import io.projectmagnest.core.openapi.auth.model.Device
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.RestController
import java.time.ZoneOffset
import java.util.UUID

/** Settings › Devices: where the user is signed in, and signing out (CORE-AUTH-8). */
@RestController
class DevicesController(
    private val devices: ManageDevicesUseCase,
) : DevicesApi {
    override fun listDevices(): ResponseEntity<List<Device>> {
        val principal = currentPrincipal()
        return ResponseEntity.ok(
            devices.list(principal.user.id.value, principal.sessionId).map {
                Device(
                    id = it.id,
                    kind =
                        when (it.kind) {
                            DeviceKind.BROWSER -> Device.Kind.BROWSER
                            DeviceKind.EXTENSION -> Device.Kind.EXTENSION
                            DeviceKind.APP -> Device.Kind.APP
                        },
                    lastUsedAt = it.lastUsedAt.atOffset(ZoneOffset.UTC),
                    current = it.current,
                    browserName = it.name.browser,
                    osName = it.name.os,
                    appName = it.appName,
                )
            },
        )
    }

    override fun signOutDevice(deviceId: UUID): ResponseEntity<Unit> {
        devices.signOut(currentPrincipal().user.id.value, deviceId)
        return ResponseEntity.noContent().build()
    }

    override fun signOutOtherDevices(): ResponseEntity<Unit> {
        val principal = currentPrincipal()
        devices.signOutOthers(principal.user.id.value, principal.sessionId)
        return ResponseEntity.noContent().build()
    }
}
