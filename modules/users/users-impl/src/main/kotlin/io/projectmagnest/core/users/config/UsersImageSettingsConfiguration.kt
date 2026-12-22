package io.projectmagnest.core.users.config

import io.projectmagnest.core.users.application.port.ImageSettingsRepository
import io.projectmagnest.core.users.application.port.UserRepository
import io.projectmagnest.core.users.application.usecase.ImageSettingsUseCase
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

/** Wires the image settings of users and of the server (CORE-IMG-14 to 16). */
@Configuration(proxyBeanMethods = false)
class UsersImageSettingsConfiguration {
    @Bean
    fun imageSettingsUseCase(
        settings: ImageSettingsRepository,
        repository: UserRepository,
    ) = ImageSettingsUseCase(settings, repository)
}
