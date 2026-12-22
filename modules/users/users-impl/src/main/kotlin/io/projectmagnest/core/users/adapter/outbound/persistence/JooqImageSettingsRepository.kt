package io.projectmagnest.core.users.adapter.outbound.persistence

import io.projectmagnest.core.users.adapter.outbound.persistence.jooq.tables.references.APP_USER
import io.projectmagnest.core.users.adapter.outbound.persistence.jooq.tables.references.SERVER_SETTING
import io.projectmagnest.core.users.api.UserId
import io.projectmagnest.core.users.application.port.ImageSettingsRepository
import io.projectmagnest.core.users.domain.ImageSaveMode
import io.projectmagnest.core.users.domain.ImageSettings
import io.projectmagnest.core.users.domain.ServerImageSettings
import org.jooq.DSLContext
import org.springframework.stereotype.Repository

/** Image settings in `users.app_user` and the single row of `users.server_setting`. */
@Repository
class JooqImageSettingsRepository(
    private val dsl: DSLContext,
) : ImageSettingsRepository {
    override fun find(id: UserId): Pair<ImageSettings, ImageSaveMode>? =
        dsl
            .select(APP_USER.IMAGE_MAX_SIDE, APP_USER.IMAGE_QUALITY, APP_USER.IMAGE_SAVE_MODE)
            .from(APP_USER)
            .where(APP_USER.ID.eq(id.value))
            .and(APP_USER.DISABLED_AT.isNull)
            .and(APP_USER.DELETED_AT.isNull)
            .fetchOne { ImageSettings.of(it.value1()!!, it.value2()!!) to ImageSaveMode.ofStored(it.value3()!!) }

    override fun update(
        id: UserId,
        settings: ImageSettings,
    ) {
        dsl
            .update(APP_USER)
            .set(APP_USER.IMAGE_MAX_SIDE, settings.maxSide)
            .set(APP_USER.IMAGE_QUALITY, settings.quality)
            .where(APP_USER.ID.eq(id.value))
            .execute()
    }

    override fun server(): ServerImageSettings =
        dsl.selectFrom(SERVER_SETTING).fetchSingle().let {
            ServerImageSettings(
                ImageSettings.of(it.defaultImageMaxSide!!, it.defaultImageQuality!!),
                it.alwaysCompress!!,
            )
        }

    override fun updateServer(settings: ServerImageSettings) {
        dsl
            .update(SERVER_SETTING)
            .set(SERVER_SETTING.DEFAULT_IMAGE_MAX_SIDE, settings.defaults.maxSide)
            .set(SERVER_SETTING.DEFAULT_IMAGE_QUALITY, settings.defaults.quality)
            .set(SERVER_SETTING.ALWAYS_COMPRESS, settings.alwaysCompress)
            .execute()
    }
}
