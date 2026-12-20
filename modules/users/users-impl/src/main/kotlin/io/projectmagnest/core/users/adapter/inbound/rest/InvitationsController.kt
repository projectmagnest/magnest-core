package io.projectmagnest.core.users.adapter.inbound.rest

import io.projectmagnest.core.common.paging.PageRequest
import io.projectmagnest.core.openapi.users.api.InvitationsApi
import io.projectmagnest.core.openapi.users.model.CreatedLink
import io.projectmagnest.core.openapi.users.model.Invitation
import io.projectmagnest.core.openapi.users.model.InvitationPage
import io.projectmagnest.core.openapi.users.model.UserReference
import io.projectmagnest.core.users.application.usecase.InvitationsUseCase
import org.springframework.http.CacheControl
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.RestController
import java.time.ZoneOffset
import java.util.UUID

/**
 * Admins' invitation links (CORE-USER-1, 3). Only admins get here (security rule on everything under
 * `/api/v1/admin/`); the use case checks again that the admin is active.
 */
@RestController
class InvitationsController(
    private val invitations: InvitationsUseCase,
) : InvitationsApi {
    override fun createInvitation(): ResponseEntity<CreatedLink> {
        val created = invitations.create(currentAccount().userId)
        return ResponseEntity
            .status(HttpStatus.CREATED)
            .cacheControl(CacheControl.noStore())
            .body(CreatedLink(path = created.path, expiresAt = created.expiresAt.atOffset(ZoneOffset.UTC)))
    }

    override fun listInvitations(
        limit: Int?,
        after: String?,
    ): ResponseEntity<InvitationPage> {
        val page = invitations.listOpen(PageRequest.of(limit, after))
        return ResponseEntity.ok(
            InvitationPage(
                items =
                    page.items.map {
                        Invitation(
                            id = it.id,
                            linkStart = it.tokenStart,
                            createdAt = it.createdAt.atOffset(ZoneOffset.UTC),
                            expiresAt = it.expiresAt.atOffset(ZoneOffset.UTC),
                            createdBy = UserReference(id = it.createdBy.value, displayName = it.createdByName),
                        )
                    },
                nextCursor = page.next?.value,
            ),
        )
    }

    override fun cancelInvitation(invitationId: UUID): ResponseEntity<Unit> {
        invitations.cancel(invitationId)
        return ResponseEntity.noContent().build()
    }
}
