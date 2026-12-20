package io.projectmagnest.core.users.adapter.inbound.rest

import io.projectmagnest.core.common.paging.PageRequest
import io.projectmagnest.core.openapi.users.api.UsersApi
import io.projectmagnest.core.openapi.users.model.AdminUser
import io.projectmagnest.core.openapi.users.model.AdminUserPage
import io.projectmagnest.core.openapi.users.model.CreatedLink
import io.projectmagnest.core.openapi.users.model.DeleteUserRequest
import io.projectmagnest.core.openapi.users.model.UserCounts
import io.projectmagnest.core.openapi.users.model.UserDeletion
import io.projectmagnest.core.openapi.users.model.UserListStatus
import io.projectmagnest.core.openapi.users.model.UserReference
import io.projectmagnest.core.openapi.users.model.UserStatus
import io.projectmagnest.core.users.api.Role
import io.projectmagnest.core.users.api.UserId
import io.projectmagnest.core.users.application.usecase.AdminUserResult
import io.projectmagnest.core.users.application.usecase.SignInHelpUseCase
import io.projectmagnest.core.users.application.usecase.UserAdministrationUseCase
import io.projectmagnest.core.users.application.usecase.UserDeletionUseCase
import io.projectmagnest.core.users.domain.UserListing
import org.springframework.http.CacheControl
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.RestController
import java.time.ZoneOffset
import java.util.UUID
import io.projectmagnest.core.openapi.users.model.Role as ApiRole
import io.projectmagnest.core.users.domain.UserStatus as DomainStatus

/**
 * Admin › Users (CORE-USER-4 to 10). Only admins get here (security rule on everything under `/api/v1/admin/`);
 * every change checks again, under the administration lock, that the caller is still an active admin.
 */
@RestController
class UsersController(
    private val administration: UserAdministrationUseCase,
    private val deletion: UserDeletionUseCase,
    private val signInHelp: SignInHelpUseCase,
) : UsersApi {
    override fun listUsers(
        status: UserListStatus?,
        q: String?,
        limit: Int?,
        after: String?,
    ): ResponseEntity<AdminUserPage> {
        val you = currentAccount().userId
        val listing = if (status == UserListStatus.DELETED) UserListing.DELETED else UserListing.CURRENT
        val page = administration.list(listing, q, PageRequest.of(limit, after))
        return ResponseEntity.ok(AdminUserPage(items = page.items.map { it.toApi(you) }, nextCursor = page.next?.value))
    }

    override fun countUsers(): ResponseEntity<UserCounts> {
        val counts = administration.counts()
        return ResponseEntity.ok(UserCounts(current = counts.current, deleted = counts.deleted))
    }

    override fun getUser(userId: UUID): ResponseEntity<AdminUser> = answer { administration.get(UserId(userId)) }

    override fun grantAdminRole(userId: UUID): ResponseEntity<AdminUser> =
        answer { administration.grantAdmin(it, UserId(userId)) }

    override fun revokeAdminRole(userId: UUID): ResponseEntity<AdminUser> =
        answer { administration.revokeAdmin(it, UserId(userId)) }

    override fun disableUser(userId: UUID): ResponseEntity<AdminUser> =
        answer { administration.disable(it, UserId(userId)) }

    override fun enableUser(userId: UUID): ResponseEntity<AdminUser> =
        answer { administration.enable(it, UserId(userId)) }

    override fun createUserResetLink(userId: UUID): ResponseEntity<CreatedLink> {
        val link = signInHelp.createResetLink(currentAccount().userId, UserId(userId))
        return ResponseEntity
            .status(HttpStatus.CREATED)
            .cacheControl(CacheControl.noStore())
            .body(CreatedLink(path = link.path, expiresAt = link.expiresAt.atOffset(ZoneOffset.UTC)))
    }

    override fun turnOffUserSecondFactor(userId: UUID): ResponseEntity<AdminUser> =
        answer {
            signInHelp.turnOffSecondFactor(it, UserId(userId))
            administration.get(UserId(userId))
        }

    override fun deleteUser(
        userId: UUID,
        deleteUserRequest: DeleteUserRequest,
    ): ResponseEntity<AdminUser> =
        answer {
            deletion.delete(it, UserId(userId), deleteUserRequest.confirmUsername)
            administration.get(UserId(userId))
        }

    override fun restoreUser(userId: UUID): ResponseEntity<AdminUser> =
        answer {
            deletion.restore(it, UserId(userId))
            administration.get(UserId(userId))
        }
}

/** Runs [action] as the signed-in admin and answers the user as they are then. */
private fun answer(action: (you: UserId) -> AdminUserResult): ResponseEntity<AdminUser> {
    val you = currentAccount().userId
    return ResponseEntity.ok(action(you).toApi(you))
}

/** The user as admins see them; never anything they keep. */
private fun AdminUserResult.toApi(you: UserId) =
    AdminUser(
        id = user.id.value,
        username = user.username,
        displayName = user.displayName,
        // Admin first, as the list shows them.
        roles = user.roles.sortedBy { it.ordinal }.map { if (it == Role.ADMIN) ApiRole.ADMIN else ApiRole.MEMBER },
        status =
            when (user.status) {
                DomainStatus.ACTIVE -> UserStatus.ACTIVE
                DomainStatus.DISABLED -> UserStatus.DISABLED
                DomainStatus.DELETED -> UserStatus.DELETED
            },
        joinedAt = user.joinedAt.atOffset(ZoneOffset.UTC),
        lastUsedAt = user.lastUsedAt?.atOffset(ZoneOffset.UTC),
        storageBytes = storageBytes,
        isYou = user.id == you,
        secondFactorSince = secondFactorSince?.atOffset(ZoneOffset.UTC),
        deletion =
            user.deletion?.let {
                UserDeletion(
                    deletedAt = it.deletedAt.atOffset(ZoneOffset.UTC),
                    deletedBy = UserReference(id = it.deletedBy.value, displayName = it.deletedByName),
                    removedAt = it.removedAt.atOffset(ZoneOffset.UTC),
                )
            },
    )
