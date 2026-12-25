package io.projectmagnest.core.auth.adapter.inbound.rest

import io.projectmagnest.core.auth.api.AppScope
import io.projectmagnest.core.openapi.auth.model.AppScope as AppScopeDto

internal fun AppScope.toDto(): AppScopeDto =
    when (this) {
        AppScope.COLLECTIONS_READ -> AppScopeDto.COLLECTIONS_COLON_READ
        AppScope.IMAGES_WRITE -> AppScopeDto.IMAGES_COLON_WRITE
        AppScope.LIBRARY_READ -> AppScopeDto.LIBRARY_COLON_READ
        AppScope.LIBRARY_WRITE -> AppScopeDto.LIBRARY_COLON_WRITE
    }
