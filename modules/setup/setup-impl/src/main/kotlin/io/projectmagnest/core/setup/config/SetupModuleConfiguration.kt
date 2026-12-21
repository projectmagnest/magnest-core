package io.projectmagnest.core.setup.config

import io.projectmagnest.core.setup.adapter.outbound.file.FileSecretKeyStore
import io.projectmagnest.core.setup.application.port.FirstAdminCreator
import io.projectmagnest.core.setup.application.port.InstallationRepository
import io.projectmagnest.core.setup.application.port.SecretKeyStore
import io.projectmagnest.core.setup.application.port.ServerVersionProvider
import io.projectmagnest.core.setup.application.port.SessionStarter
import io.projectmagnest.core.setup.application.port.SetupAttemptStore
import io.projectmagnest.core.setup.application.port.SetupCodeProvider
import io.projectmagnest.core.setup.application.usecase.AnnounceSetupUseCase
import io.projectmagnest.core.setup.application.usecase.CheckSetupAccessUseCase
import io.projectmagnest.core.setup.application.usecase.CompleteSetupUseCase
import io.projectmagnest.core.setup.application.usecase.EnsureSecretKeyUseCase
import io.projectmagnest.core.setup.application.usecase.GetServerInfoUseCase
import io.projectmagnest.core.setup.application.usecase.GetSetupStatusUseCase
import io.projectmagnest.core.setup.application.usecase.RecordFirstStartUseCase
import io.projectmagnest.core.setup.domain.InstallationSettings
import io.projectmagnest.core.setup.domain.ServerIdentityKeyPair
import io.projectmagnest.core.setup.domain.ServerSecretKey
import org.springframework.beans.factory.config.BeanFactoryPostProcessor
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.core.env.Environment
import java.time.Clock

/**
 * Wires the setup context. Domain and application classes are plain Kotlin and created here. Public endpoints are in
 * [SetupPublicEndpoints], the server's identity in [ServerIdentityConfiguration].
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(SetupProperties::class)
class SetupModuleConfiguration {
    /** The checked setting for the other beans; [checkInstallationType] already refused a wrong one. */
    @Bean
    fun installationSettings(properties: SetupProperties): InstallationSettings =
        InstallationSettings.fromSetting(properties.installationType)

    @Bean
    fun secretKeyStore(properties: SetupProperties): SecretKeyStore = FileSecretKeyStore(properties.dataDir)

    /**
     * Created (or read) while the server starts; a broken, missing or foreign key file stops the start (CORE-START-1).
     * Needs the database: Spring Boot runs the migrations before jOOQ is used.
     */
    @Bean
    fun serverSecretKey(
        store: SecretKeyStore,
        installations: InstallationRepository,
        properties: SetupProperties,
    ): ServerSecretKey = EnsureSecretKeyUseCase(store, installations, properties.replaceLostSecretKey).execute()

    @Bean
    fun recordFirstStartUseCase(
        repository: InstallationRepository,
        clock: Clock,
        serverSecretKey: ServerSecretKey,
        identity: ServerIdentityKeyPair,
    ) = RecordFirstStartUseCase(repository, clock, serverSecretKey.check(), identity.publicKey())

    @Bean
    fun getServerInfoUseCase(
        settings: InstallationSettings,
        versionProvider: ServerVersionProvider,
        repository: InstallationRepository,
        identity: ServerIdentityKeyPair,
    ) = GetServerInfoUseCase(settings, versionProvider, repository, identity)

    @Bean
    fun getSetupStatusUseCase(
        repository: InstallationRepository,
        settings: InstallationSettings,
    ) = GetSetupStatusUseCase(repository, settings)

    @Bean
    fun announceSetupUseCase(
        repository: InstallationRepository,
        settings: InstallationSettings,
        setupCode: SetupCodeProvider,
    ) = AnnounceSetupUseCase(repository, settings, setupCode)

    @Bean
    fun checkSetupAccessUseCase(
        settings: InstallationSettings,
        setupCode: SetupCodeProvider,
        attempts: SetupAttemptStore,
        clock: Clock,
    ) = CheckSetupAccessUseCase(settings, setupCode, attempts, clock)

    @Bean
    fun completeSetupUseCase(
        access: CheckSetupAccessUseCase,
        repository: InstallationRepository,
        firstAdmin: FirstAdminCreator,
        sessions: SessionStarter,
        clock: Clock,
    ) = CompleteSetupUseCase(access, repository, firstAdmin, sessions, clock)

    companion object {
        /**
         * Fails the start when the installation type is missing or wrong (CORE-START-2), before any bean is created:
         * a bean factory post-processor runs after the settings are read and before the database or anything else
         * is used, whatever order the other beans are created in. Static, as Spring requires for post-processors.
         */
        @Bean
        @JvmStatic
        fun checkInstallationType(environment: Environment): BeanFactoryPostProcessor {
            val raw = environment.getProperty("magnest.installation-type")
            return BeanFactoryPostProcessor { InstallationSettings.fromSetting(raw) }
        }
    }
}
