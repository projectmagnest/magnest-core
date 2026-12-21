package io.projectmagnest.core.content.config

import io.projectmagnest.core.auth.api.AppScope
import io.projectmagnest.core.auth.api.AppTokenEndpoint
import io.projectmagnest.core.openapi.content.api.CollectionsApi
import io.projectmagnest.core.openapi.content.api.ImagesApi
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

/**
 * What apps and browser extensions may call with their token (CORE-AUTH-7): the collections list for "Save to" and
 * saving images, with creating a collection on the way (EXT-IMG-1 to 3). Everything else of content stays closed
 * to them.
 */
@Configuration(proxyBeanMethods = false)
class ContentAppTokenEndpoints {
    @Bean
    fun listCollectionNamesForApps() =
        AppTokenEndpoint(CollectionsApi.PATH_LIST_COLLECTION_NAMES, "GET", AppScope.COLLECTIONS_READ)

    @Bean
    fun createCollectionForApps() =
        AppTokenEndpoint(CollectionsApi.PATH_CREATE_COLLECTION, "POST", AppScope.IMAGES_WRITE)

    @Bean
    fun uploadImageForApps() = AppTokenEndpoint(ImagesApi.PATH_UPLOAD_IMAGE, "POST", AppScope.IMAGES_WRITE)

    @Bean
    fun imageLimitsForApps() = AppTokenEndpoint(ImagesApi.PATH_GET_IMAGE_LIMITS, "GET", AppScope.IMAGES_WRITE)

    @Bean
    fun diskSpaceForApps() = AppTokenEndpoint(ImagesApi.PATH_GET_DISK_SPACE, "GET", AppScope.IMAGES_WRITE)
}
