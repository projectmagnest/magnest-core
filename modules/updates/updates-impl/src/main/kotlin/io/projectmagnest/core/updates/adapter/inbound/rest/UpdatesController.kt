package io.projectmagnest.core.updates.adapter.inbound.rest

import io.projectmagnest.core.openapi.updates.api.UpdatesApi
import io.projectmagnest.core.openapi.updates.model.AvailableUpdate
import io.projectmagnest.core.openapi.updates.model.ReleaseNotesSection
import io.projectmagnest.core.openapi.updates.model.UpdateDismissal
import io.projectmagnest.core.openapi.updates.model.UpdateRequest
import io.projectmagnest.core.openapi.updates.model.UpdateSettings
import io.projectmagnest.core.openapi.updates.model.Updates
import io.projectmagnest.core.updates.application.usecase.StartUpdateUseCase
import io.projectmagnest.core.updates.application.usecase.UpdatesOverviewResult
import io.projectmagnest.core.updates.application.usecase.UpdatesOverviewUseCase
import io.projectmagnest.core.updates.domain.Release
import io.projectmagnest.core.updates.domain.ReleaseNotes
import io.projectmagnest.core.updates.domain.UpdateAdminRequiredException
import io.projectmagnest.core.updates.domain.UpdateRun
import io.projectmagnest.core.users.api.AccountPrincipal
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.security.core.context.SecurityContextHolder
import org.springframework.web.bind.annotation.RestController
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.UUID
import io.projectmagnest.core.openapi.updates.model.ReleaseNotes as ApiReleaseNotes
import io.projectmagnest.core.openapi.updates.model.UpdateRun as ApiUpdateRun

/** Admin › Updates, the banner and "Update now" (CORE-UPD-1 to 7). Only admins get here (`/api/v1/admin/`). */
@RestController
class UpdatesController(
    private val overview: UpdatesOverviewUseCase,
    private val start: StartUpdateUseCase,
) : UpdatesApi {
    override fun getUpdates(): ResponseEntity<Updates> = ResponseEntity.ok(overview.overview(admin()).toApi())

    override fun changeUpdateSettings(updateSettings: UpdateSettings): ResponseEntity<Updates> =
        ResponseEntity.ok(overview.changeCheck(admin(), updateSettings.checkEnabled).toApi())

    override fun checkForUpdates(): ResponseEntity<Updates> = ResponseEntity.ok(overview.checkNow(admin()).toApi())

    override fun dismissUpdate(updateDismissal: UpdateDismissal): ResponseEntity<Unit> {
        overview.dismiss(admin(), updateDismissal.version)
        return ResponseEntity.noContent().build()
    }

    override fun startUpdate(updateRequest: UpdateRequest): ResponseEntity<ApiUpdateRun> =
        ResponseEntity.status(HttpStatus.ACCEPTED).body(start.execute(admin(), updateRequest.version).toApi())

    /** The signed-in admin; apps and extensions never reach admin features, also with an admin's token. */
    private fun admin(): UUID {
        val principal =
            SecurityContextHolder.getContext().authentication?.principal as? AccountPrincipal
                ?: error("Signed-in request without an AccountPrincipal")
        if (!principal.isAdmin) throw UpdateAdminRequiredException()
        return principal.userId.value
    }

    private fun UpdatesOverviewResult.toApi() =
        Updates(
            currentVersion = currentVersion,
            checkEnabled = check.enabled,
            lastCheckFailed = check.lastCheckFailed,
            updaterInstalled = updaterInstalled,
            dismissed = dismissed,
            lastCheckedAt = check.lastCheckedAt?.let(::utc),
            available =
                offer?.let { offer ->
                    AvailableUpdate(
                        version = offer.target.version.toString(),
                        releases = offer.releases.map { it.toApi() },
                        publishedAt = offer.target.publishedAt?.let(::utc),
                    )
                },
            run = run?.toApi(),
        )

    private fun Release.toApi(): ApiReleaseNotes {
        val notes = ReleaseNotes.parse(notes)
        return ApiReleaseNotes(
            version = version.toString(),
            alpha = version.isAlpha,
            sections =
                notes.sections.map { section ->
                    ReleaseNotesSection(ReleaseNotesSection.Kind.valueOf(section.kind.name), section.items)
                },
            publishedAt = publishedAt?.let(::utc),
            apiVersion = notes.apiVersion,
            adminNotes = notes.adminNotes,
        )
    }

    private fun utc(instant: Instant): OffsetDateTime = instant.atOffset(ZoneOffset.UTC)

    companion object {
        fun UpdateRun.toApi() =
            ApiUpdateRun(
                id = id,
                fromVersion = from,
                toVersion = to,
                state = ApiUpdateRun.State.valueOf(state.name),
                startedAt = startedAt.atOffset(ZoneOffset.UTC),
                errorCode = errorCode,
                details = details.takeIf { it.isNotEmpty() },
                finishedAt = finishedAt?.atOffset(ZoneOffset.UTC),
            )
    }
}
