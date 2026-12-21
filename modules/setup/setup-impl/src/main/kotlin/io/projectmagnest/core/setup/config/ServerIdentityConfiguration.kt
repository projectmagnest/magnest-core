package io.projectmagnest.core.setup.config

import io.projectmagnest.core.setup.adapter.outbound.file.FileServerIdentityStore
import io.projectmagnest.core.setup.application.port.AppAccess
import io.projectmagnest.core.setup.application.port.InstallationRepository
import io.projectmagnest.core.setup.application.port.RequestRateLimit
import io.projectmagnest.core.setup.application.port.ServerIdentityStore
import io.projectmagnest.core.setup.application.usecase.EnsureServerIdentityUseCase
import io.projectmagnest.core.setup.application.usecase.ProveServerIdentityUseCase
import io.projectmagnest.core.setup.domain.ServerIdentityKeyPair
import io.projectmagnest.core.setup.domain.ServerSecretKey
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

/** Wires the server's identity, which apps and browser extensions pin (EXT-CONN-4). */
@Configuration(proxyBeanMethods = false)
class ServerIdentityConfiguration {
    @Bean
    fun serverIdentityStore(properties: SetupProperties): ServerIdentityStore =
        FileServerIdentityStore(properties.dataDir)

    /**
     * The server's identity, created (or read) while the server starts like the secret key; a broken, missing or
     * foreign key file stops the start. [serverSecretKey] is checked first: when the data folder is wrong, its message
     * is the one the admin needs.
     */
    @Bean
    fun serverIdentityKeyPair(
        @Suppress("UNUSED_PARAMETER") serverSecretKey: ServerSecretKey,
        store: ServerIdentityStore,
        installations: InstallationRepository,
        appAccess: AppAccess,
        properties: SetupProperties,
    ): ServerIdentityKeyPair =
        EnsureServerIdentityUseCase(store, installations, appAccess, properties.replaceLostIdentity).execute()

    @Bean
    fun proveServerIdentityUseCase(
        identity: ServerIdentityKeyPair,
        rateLimit: RequestRateLimit,
    ) = ProveServerIdentityUseCase(identity, rateLimit)
}
