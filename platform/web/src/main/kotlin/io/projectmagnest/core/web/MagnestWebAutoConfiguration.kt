package io.projectmagnest.core.web

import org.springframework.boot.autoconfigure.AutoConfiguration
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.boot.web.servlet.FilterRegistrationBean
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Import
import org.springframework.core.Ordered
import java.time.Clock

/** Shared setup for all modules. Listed in META-INF/spring/...AutoConfiguration.imports. */
@AutoConfiguration
@Import(ProblemDetailsAdvice::class)
@EnableConfigurationProperties(TrustedProxyProperties::class)
class MagnestWebAutoConfiguration {
    /** The one clock of the server, always UTC. Tests replace it with a fixed clock. */
    @Bean
    @ConditionalOnMissingBean
    fun clock(): Clock = Clock.systemUTC()

    /** Runs before everything else, including Spring Security, so all code sees the real scheme and address. */
    @Bean
    fun trustedProxyFilter(properties: TrustedProxyProperties): FilterRegistrationBean<TrustedProxyFilter> =
        FilterRegistrationBean(TrustedProxyFilter.of(properties.trustedProxies)).apply {
            order = Ordered.HIGHEST_PRECEDENCE
        }
}
