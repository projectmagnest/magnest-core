package io.projectmagnest.core.updates.config

import io.projectmagnest.core.updates.adapter.inbound.web.ChangesDuringUpdateFilter
import io.projectmagnest.core.updates.adapter.outbound.github.GitHubReleaseSource
import io.projectmagnest.core.updates.adapter.outbound.updater.HttpUpdater
import io.projectmagnest.core.updates.application.port.AdminCheck
import io.projectmagnest.core.updates.application.port.ChangeGate
import io.projectmagnest.core.updates.application.port.CopyBeforeUpdate
import io.projectmagnest.core.updates.application.port.ReleaseSource
import io.projectmagnest.core.updates.application.port.UpdateChecks
import io.projectmagnest.core.updates.application.port.UpdateRuns
import io.projectmagnest.core.updates.application.port.Updater
import io.projectmagnest.core.updates.application.usecase.AdvanceUpdateRunUseCase
import io.projectmagnest.core.updates.application.usecase.CheckForUpdatesUseCase
import io.projectmagnest.core.updates.application.usecase.GetUpdateStateUseCase
import io.projectmagnest.core.updates.application.usecase.StartUpdateUseCase
import io.projectmagnest.core.updates.application.usecase.UpdatesOverviewUseCase
import org.springframework.beans.factory.ObjectProvider
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.boot.info.BuildProperties
import org.springframework.boot.web.servlet.FilterRegistrationBean
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.core.Ordered
import org.springframework.web.client.RestClient
import java.time.Clock

/** The updates context (CORE-UPD-1 to 8). See modules/updates/docs/index.md. */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(UpdatesProperties::class)
class UpdatesModuleConfiguration {
    @Bean
    fun updatesServerVersion(buildProperties: ObjectProvider<BuildProperties>) =
        UpdatesServerVersion(buildProperties.ifAvailable?.version ?: "dev")

    @Bean
    fun gitHubReleaseSource(
        builder: ObjectProvider<RestClient.Builder>,
        properties: UpdatesProperties,
    ): ReleaseSource = GitHubReleaseSource(builder.getIfAvailable(RestClient::builder), properties.releasesUrl)

    @Bean
    fun httpUpdater(
        builder: ObjectProvider<RestClient.Builder>,
        properties: UpdatesProperties,
    ): Updater =
        HttpUpdater(builder.getIfAvailable(RestClient::builder), properties.updaterUrl, properties.updaterKeyFile)

    @Bean
    fun checkForUpdatesUseCase(
        source: ReleaseSource,
        repository: UpdateChecks,
        clock: Clock,
        version: UpdatesServerVersion,
    ) = CheckForUpdatesUseCase(source, repository, clock, version.value)

    @Bean
    fun updatesOverviewUseCase(
        repository: UpdateChecks,
        runs: UpdateRuns,
        updater: Updater,
        admins: AdminCheck,
        check: CheckForUpdatesUseCase,
        clock: Clock,
        version: UpdatesServerVersion,
    ) = UpdatesOverviewUseCase(repository, runs, updater, admins, check, clock, version.value)

    @Bean
    fun startUpdateUseCase(
        checks: UpdateChecks,
        repository: UpdateRuns,
        updater: Updater,
        admins: AdminCheck,
        clock: Clock,
        version: UpdatesServerVersion,
    ) = StartUpdateUseCase(checks, repository, updater, admins, clock, version.value)

    @Bean
    fun advanceUpdateRunUseCase(
        repository: UpdateRuns,
        updater: Updater,
        copies: CopyBeforeUpdate,
        gate: ChangeGate,
        clock: Clock,
        version: UpdatesServerVersion,
    ) = AdvanceUpdateRunUseCase(repository, updater, copies, gate, clock, version.value)

    @Bean
    fun getUpdateStateUseCase(
        repository: UpdateRuns,
        gate: ChangeGate,
    ) = GetUpdateStateUseCase(repository, gate)

    /** Before Spring Security, so that a refused change never reaches anything else. */
    @Bean
    fun changesDuringUpdateFilter(gate: ChangeGate): FilterRegistrationBean<ChangesDuringUpdateFilter> =
        FilterRegistrationBean(ChangesDuringUpdateFilter(gate)).apply { order = FILTER_ORDER }
}

private const val FILTER_ORDER = Ordered.HIGHEST_PRECEDENCE + 10

/** This server's version. */
data class UpdatesServerVersion(
    val value: String,
)
