package io.projectmagnest.core.auth.config

import io.projectmagnest.core.auth.application.port.UserDirectory
import io.projectmagnest.core.auth.application.port.WebSessionRepository
import io.projectmagnest.core.auth.application.usecase.AuthenticateWebSessionUseCase
import io.projectmagnest.core.auth.application.usecase.EndWebSessionUseCase
import io.projectmagnest.core.auth.application.usecase.StartWebSessionUseCase
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import java.time.Clock

/** Wires the auth context. Domain and application classes are plain Kotlin and created here. */
@Configuration(proxyBeanMethods = false)
class AuthModuleConfiguration {
    @Bean
    fun startWebSessionUseCase(
        repository: WebSessionRepository,
        clock: Clock,
    ) = StartWebSessionUseCase(repository, clock)

    @Bean
    fun authenticateWebSessionUseCase(
        repository: WebSessionRepository,
        users: UserDirectory,
        clock: Clock,
    ) = AuthenticateWebSessionUseCase(repository, users, clock)

    @Bean
    fun endWebSessionUseCase(repository: WebSessionRepository) = EndWebSessionUseCase(repository)
}
