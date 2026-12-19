package io.projectmagnest.core.app.web

import org.springframework.context.annotation.Configuration
import org.springframework.core.io.ClassPathResource
import org.springframework.core.io.Resource
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer
import org.springframework.web.servlet.resource.PathResourceResolver

/**
 * Serves the web app (built by :web into classpath:/static) and lets it handle its own routes:
 * a path that is not a file and not under /api or /actuator returns index.html.
 */
@Configuration(proxyBeanMethods = false)
class WebAppConfiguration : WebMvcConfigurer {
    override fun addResourceHandlers(registry: ResourceHandlerRegistry) {
        registry
            .addResourceHandler("/**")
            .addResourceLocations(STATIC_LOCATION)
            .resourceChain(true)
            .addResolver(SpaFallbackResolver())
    }

    private class SpaFallbackResolver : PathResourceResolver() {
        override fun getResource(
            resourcePath: String,
            location: Resource,
        ): Resource? {
            val requested = location.createRelative(resourcePath)
            return when {
                requested.exists() && requested.isReadable -> requested
                resourcePath.startsWith("api/") || resourcePath.startsWith("actuator/") -> null
                else -> ClassPathResource("static/index.html").takeIf { it.exists() }
            }
        }
    }

    private companion object {
        const val STATIC_LOCATION = "classpath:/static/"
    }
}
