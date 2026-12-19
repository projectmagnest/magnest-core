package io.projectmagnest.core.setup.config

import io.projectmagnest.core.auth.api.PublicEndpoint
import io.projectmagnest.core.openapi.setup.api.ServerApi
import io.projectmagnest.core.setup.application.port.InstallationRepository
import io.projectmagnest.core.setup.application.port.ServerVersionProvider
import io.projectmagnest.core.setup.application.usecase.GetServerInfoUseCase
import io.projectmagnest.core.setup.application.usecase.RecordFirstStartUseCase
import io.projectmagnest.core.setup.domain.InstallationSettings
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import java.time.Clock

/** Wires the setup context. Domain and application classes are plain Kotlin and created here. */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(SetupProperties::class)
class SetupModuleConfiguration {
    /** Fails the start when the installation type is missing or wrong (CORE-START-2). */
    @Bean
    fun installationSettings(properties: SetupProperties): InstallationSettings =
        InstallationSettings.fromSetting(properties.installationType)

    @Bean
    fun recordFirstStartUseCase(
        repository: InstallationRepository,
        clock: Clock,
    ) = RecordFirstStartUseCase(repository, clock)

    @Bean
    fun getServerInfoUseCase(
        settings: InstallationSettings,
        versionProvider: ServerVersionProvider,
    ) = GetServerInfoUseCase(settings, versionProvider)

    @Bean
    fun serverInfoPublicEndpoint() = PublicEndpoint(ServerApi.PATH_GET_SERVER_INFO, "GET")
}
