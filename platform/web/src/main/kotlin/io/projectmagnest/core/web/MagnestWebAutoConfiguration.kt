package io.projectmagnest.core.web

import org.springframework.boot.autoconfigure.AutoConfiguration
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Import
import java.time.Clock

/** Shared setup for all modules. Listed in META-INF/spring/...AutoConfiguration.imports. */
@AutoConfiguration
@Import(ProblemDetailsAdvice::class)
class MagnestWebAutoConfiguration {
    /** The one clock of the server, always UTC. Tests replace it with a fixed clock. */
    @Bean
    @ConditionalOnMissingBean
    fun clock(): Clock = Clock.systemUTC()
}
