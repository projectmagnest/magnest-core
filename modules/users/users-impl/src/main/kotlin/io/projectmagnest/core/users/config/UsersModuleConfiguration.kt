package io.projectmagnest.core.users.config

import io.projectmagnest.core.users.application.port.PasswordHasher
import io.projectmagnest.core.users.application.port.UserRepository
import io.projectmagnest.core.users.application.usecase.CreateFirstAdminUseCase
import io.projectmagnest.core.users.application.usecase.FindActiveUserUseCase
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import java.time.Clock

/** Wires the users context. Domain and application classes are plain Kotlin and created here. */
@Configuration(proxyBeanMethods = false)
class UsersModuleConfiguration {
    @Bean
    fun createFirstAdminUseCase(
        repository: UserRepository,
        passwordHasher: PasswordHasher,
        clock: Clock,
    ) = CreateFirstAdminUseCase(repository, passwordHasher, clock)

    @Bean
    fun findActiveUserUseCase(repository: UserRepository) = FindActiveUserUseCase(repository)
}
