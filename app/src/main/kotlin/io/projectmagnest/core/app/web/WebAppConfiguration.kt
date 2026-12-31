package io.projectmagnest.core.app.web

import org.springframework.context.annotation.Configuration
import org.springframework.core.io.ClassPathResource
import org.springframework.core.io.Resource
import org.springframework.http.CacheControl
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer
import org.springframework.web.servlet.resource.PathResourceResolver

/**
 * Serves the web app (built by :web into classpath:/static) and lets it handle its own routes:
 * a path that is not a file, has no file extension and is not under /api or /actuator returns index.html.
 * A missing file (`/apple-touch-icon-precomposed.png`, an old `/assets/index-abc.js`) answers 404, never the page.
 *
 * index.html and the files at the root (the browser icons) are sent with `Cache-Control: no-cache`: browsers check
 * them again on every load, so they see a new version at once. `/assets` holds Vite's files with a hash in their
 * name and keeps the default. See app/docs/web-app.md.
 */
@Configuration(proxyBeanMethods = false)
class WebAppConfiguration : WebMvcConfigurer {
    override fun addResourceHandlers(registry: ResourceHandlerRegistry) {
        registry
            .addResourceHandler("/assets/**")
            .addResourceLocations("$STATIC_LOCATION$ASSETS/")
            .resourceChain(true)
        registry
            .addResourceHandler("/**")
            .addResourceLocations(STATIC_LOCATION)
            .setCacheControl(CacheControl.noCache())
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
                looksLikeFile(resourcePath) -> null
                else -> ClassPathResource("static/index.html").takeIf { it.exists() }
            }
        }
    }

    private companion object {
        const val STATIC_LOCATION = "classpath:/static/"
        const val ASSETS = "assets"
        private val FILE_EXTENSION = Regex("""\.[A-Za-z0-9]{1,8}$""")

        /** A path whose last part ends in a file extension (`favicon.ico`, `x.js.map`); client routes have none. */
        fun looksLikeFile(resourcePath: String): Boolean =
            resourcePath.startsWith("$ASSETS/") || FILE_EXTENSION.containsMatchIn(resourcePath.substringAfterLast('/'))
    }
}
