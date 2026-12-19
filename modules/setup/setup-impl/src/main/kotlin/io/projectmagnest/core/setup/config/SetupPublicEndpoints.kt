package io.projectmagnest.core.setup.config

import io.projectmagnest.core.auth.api.PublicEndpoint
import io.projectmagnest.core.openapi.setup.api.ServerApi
import io.projectmagnest.core.openapi.setup.api.SetupApi
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

/** The setup context's endpoints that need no sign-in. Everything else under /api does. */
@Configuration(proxyBeanMethods = false)
class SetupPublicEndpoints {
    /** Apps and extensions check the server before anyone signs in. */
    @Bean
    fun serverInfoPublicEndpoint() = PublicEndpoint(ServerApi.PATH_GET_SERVER_INFO, "GET")

    /** The web app asks before anyone can sign in: is setup open, is a code needed, is HTTPS needed? */
    @Bean
    fun setupStatusPublicEndpoint() = PublicEndpoint(SetupApi.PATH_GET_SETUP_STATUS, "GET")

    /** Nobody can sign in before the first admin exists; the use case refuses once setup is completed. */
    @Bean
    fun createFirstAdminPublicEndpoint() = PublicEndpoint(SetupApi.PATH_CREATE_FIRST_ADMIN, "POST")
}
