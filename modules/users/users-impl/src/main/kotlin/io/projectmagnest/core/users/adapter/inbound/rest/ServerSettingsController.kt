package io.projectmagnest.core.users.adapter.inbound.rest

import io.projectmagnest.core.openapi.users.api.ServerSettingsApi
import io.projectmagnest.core.users.application.usecase.ImageSettingsUseCase
import io.projectmagnest.core.users.domain.ServerImageSettings
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.RestController
import io.projectmagnest.core.openapi.users.model.ServerImageSettings as ApiServerImageSettings

/** Admin › Images (CORE-IMG-15, 16). Only admins get here (security rule on `/api/v1/admin/`). */
@RestController
class ServerSettingsController(
    private val images: ImageSettingsUseCase,
) : ServerSettingsApi {
    override fun getServerImageSettings(): ResponseEntity<ApiServerImageSettings> =
        ResponseEntity.ok(images.server(currentAccount().userId).toApi())

    override fun changeServerImageSettings(
        serverImageSettings: ApiServerImageSettings,
    ): ResponseEntity<ApiServerImageSettings> =
        ResponseEntity.ok(
            images
                .changeServer(
                    currentAccount().userId,
                    serverImageSettings.defaultMaxSide,
                    serverImageSettings.defaultQuality,
                    serverImageSettings.alwaysCompress,
                ).toApi(),
        )

    private fun ServerImageSettings.toApi() =
        ApiServerImageSettings(
            defaultMaxSide = defaults.maxSide,
            defaultQuality = defaults.quality,
            alwaysCompress = alwaysCompress,
        )
}
