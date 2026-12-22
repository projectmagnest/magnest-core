package io.projectmagnest.core.content.application.port

import io.projectmagnest.core.content.domain.SaveSettings
import java.util.UUID

/** The owner's settings for saving images (CORE-IMG-3, 14, 16), kept by the users context. */
fun interface SaveSettingsSource {
    fun of(owner: UUID): SaveSettings
}
