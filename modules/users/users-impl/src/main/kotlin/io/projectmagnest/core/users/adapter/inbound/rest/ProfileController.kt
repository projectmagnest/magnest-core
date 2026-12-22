package io.projectmagnest.core.users.adapter.inbound.rest

import io.projectmagnest.core.openapi.users.api.ProfileApi
import io.projectmagnest.core.openapi.users.model.EmailChange
import io.projectmagnest.core.openapi.users.model.ImageSaveModeChange
import io.projectmagnest.core.openapi.users.model.ImageSettings
import io.projectmagnest.core.openapi.users.model.ImageSettingsChange
import io.projectmagnest.core.openapi.users.model.ProfileUpdate
import io.projectmagnest.core.openapi.users.model.SaveMode
import io.projectmagnest.core.users.application.usecase.ImageSettingsUseCase
import io.projectmagnest.core.users.application.usecase.ProfileUseCase
import io.projectmagnest.core.users.domain.ImageSaveMode
import io.projectmagnest.core.users.domain.Profile
import io.projectmagnest.core.users.domain.UserImageSettings
import jakarta.servlet.http.HttpServletRequest
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.RestController
import io.projectmagnest.core.openapi.users.model.Profile as ApiProfile

/**
 * Settings › Profile (CORE-USER-11) and Settings › Images (CORE-IMG-14): any signed-in user, only their own account.
 */
@RestController
class ProfileController(
    private val profiles: ProfileUseCase,
    private val images: ImageSettingsUseCase,
    private val request: HttpServletRequest,
) : ProfileApi {
    override fun getProfile(): ResponseEntity<ApiProfile> =
        ResponseEntity.ok(profiles.get(currentAccount().userId).toApi())

    override fun updateProfile(profileUpdate: ProfileUpdate): ResponseEntity<ApiProfile> =
        ResponseEntity.ok(profiles.changeDisplayName(currentAccount().userId, profileUpdate.displayName).toApi())

    override fun changeEmail(emailChange: EmailChange): ResponseEntity<ApiProfile> =
        ResponseEntity.ok(
            profiles
                .changeEmail(currentAccount().userId, emailChange.email, emailChange.password, request.remoteAddr)
                .toApi(),
        )

    override fun changeImageSaveMode(imageSaveModeChange: ImageSaveModeChange): ResponseEntity<ApiProfile> =
        ResponseEntity.ok(
            profiles
                .changeImageSaveMode(
                    currentAccount().userId,
                    ImageSaveMode.valueOf(imageSaveModeChange.imageSaveMode.name),
                ).toApi(),
        )

    override fun getImageSettings(): ResponseEntity<ImageSettings> =
        ResponseEntity.ok(images.get(currentAccount().userId).toApi())

    override fun changeImageSettings(imageSettingsChange: ImageSettingsChange): ResponseEntity<ImageSettings> =
        ResponseEntity.ok(
            images
                .change(currentAccount().userId, imageSettingsChange.maxSide, imageSettingsChange.quality)
                .toApi(),
        )

    private fun UserImageSettings.toApi() =
        ImageSettings(maxSide = settings.maxSide, quality = settings.quality, alwaysCompress = alwaysCompress)

    private fun Profile.toApi() =
        ApiProfile(
            username = username,
            displayName = displayName,
            email = email,
            imageSaveMode = SaveMode.valueOf(imageSaveMode.name),
        )
}
