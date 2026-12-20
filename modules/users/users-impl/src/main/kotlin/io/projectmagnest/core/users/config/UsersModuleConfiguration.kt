package io.projectmagnest.core.users.config

import io.projectmagnest.core.users.application.port.AccountNoticeRepository
import io.projectmagnest.core.users.application.port.OneTimeLinkRepository
import io.projectmagnest.core.users.application.port.PasswordHasher
import io.projectmagnest.core.users.application.port.UserRepository
import io.projectmagnest.core.users.application.usecase.AccountNoticesUseCase
import io.projectmagnest.core.users.application.usecase.CheckPasswordUseCase
import io.projectmagnest.core.users.application.usecase.CreateFirstAdminUseCase
import io.projectmagnest.core.users.application.usecase.FindActiveUserUseCase
import io.projectmagnest.core.users.application.usecase.ResetLinksUseCase
import io.projectmagnest.core.users.application.usecase.SetPasswordUseCase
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

    @Bean
    fun checkPasswordUseCase(
        repository: UserRepository,
        passwordHasher: PasswordHasher,
    ) = CheckPasswordUseCase(repository, passwordHasher)

    @Bean
    fun setPasswordUseCase(
        repository: UserRepository,
        passwordHasher: PasswordHasher,
    ) = SetPasswordUseCase(repository, passwordHasher)

    @Bean
    fun resetLinksUseCase(
        repository: UserRepository,
        links: OneTimeLinkRepository,
        notices: AccountNoticeRepository,
        passwordHasher: PasswordHasher,
        clock: Clock,
    ) = ResetLinksUseCase(repository, links, notices, passwordHasher, clock)

    @Bean
    fun accountNoticesUseCase(
        notices: AccountNoticeRepository,
        clock: Clock,
    ) = AccountNoticesUseCase(notices, clock)
}
