package io.projectmagnest.core.auth

import io.projectmagnest.core.auth.api.AppScope
import io.projectmagnest.core.auth.api.AppTokenEndpoint
import io.projectmagnest.core.auth.api.MagnestPrincipal
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RestController

/**
 * Endpoints of other contexts are not on the classpath of auth's component tests; these stand in for them: one open
 * to tokens that may read collections (or the library), one to tokens that may save images, one each for reading and
 * changing the library, one not open to apps, one for admins.
 */
@RestController
class AppTokenTestController {
    @GetMapping(COLLECTIONS)
    fun collections(
        @AuthenticationPrincipal principal: MagnestPrincipal,
    ) = mapOf("user" to principal.user.username, "admin" to principal.isAdmin)

    @PostMapping(IMAGES)
    fun images(): Map<String, String> = mapOf("saved" to "yes")

    @GetMapping(LIBRARY)
    fun library(): Map<String, String> = mapOf("library" to "read")

    @PostMapping(LIBRARY)
    fun changeLibrary(): Map<String, String> = mapOf("library" to "changed")

    @GetMapping(CLOSED)
    fun closed(): Map<String, String> = mapOf("open" to "no")

    @GetMapping(ADMIN)
    fun admin(): Map<String, String> = mapOf("admin" to "yes")

    companion object {
        const val COLLECTIONS = "/api/v1/test/collections"
        const val IMAGES = "/api/v1/test/images"
        const val LIBRARY = "/api/v1/test/library"
        const val CLOSED = "/api/v1/test/closed"
        const val ADMIN = "/api/v1/admin/test"
    }
}

@Configuration(proxyBeanMethods = false)
class AppTokenTestEndpoints {
    @Bean
    fun testCollectionsEndpoint() =
        AppTokenEndpoint(AppTokenTestController.COLLECTIONS, "GET", AppScope.COLLECTIONS_READ)

    @Bean
    fun testImagesEndpoint() = AppTokenEndpoint(AppTokenTestController.IMAGES, "POST", AppScope.IMAGES_WRITE)

    /** A second declaration of the same endpoint: either permission opens it (CORE-AUTH-13). */
    @Bean
    fun testCollectionsForLibraryEndpoint() =
        AppTokenEndpoint(AppTokenTestController.COLLECTIONS, "GET", AppScope.LIBRARY_READ)

    @Bean
    fun testLibraryEndpoint() = AppTokenEndpoint(AppTokenTestController.LIBRARY, "GET", AppScope.LIBRARY_READ)

    @Bean
    fun testChangeLibraryEndpoint() = AppTokenEndpoint(AppTokenTestController.LIBRARY, "POST", AppScope.LIBRARY_WRITE)

    /** Declared, but the admin rule still refuses tokens: admin features are never open to apps. */
    @Bean
    fun testAdminEndpoint() = AppTokenEndpoint(AppTokenTestController.ADMIN, "GET", AppScope.COLLECTIONS_READ)
}
