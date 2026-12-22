package io.projectmagnest.core.content.adapter.outbound.users

import io.projectmagnest.core.content.application.port.SaveSettingsSource
import io.projectmagnest.core.content.domain.SaveSettings
import io.projectmagnest.core.users.api.UserId
import io.projectmagnest.core.users.api.UsersFacade
import org.springframework.stereotype.Component
import java.util.UUID

/** [SaveSettingsSource] from users-api. */
@Component
class UsersFacadeSaveSettings(
    private val users: UsersFacade,
) : SaveSettingsSource {
    override fun of(owner: UUID): SaveSettings =
        users.imageSaveSettings(UserId(owner))?.let {
            SaveSettings(it.lastChoiceCompressed, it.maxSide, it.quality, it.alwaysCompress)
        } ?: SaveSettings.DEFAULT
}
