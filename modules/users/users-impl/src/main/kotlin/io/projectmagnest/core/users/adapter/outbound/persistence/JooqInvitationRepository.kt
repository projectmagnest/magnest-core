package io.projectmagnest.core.users.adapter.outbound.persistence

import io.projectmagnest.core.common.paging.Page
import io.projectmagnest.core.common.paging.PageRequest
import io.projectmagnest.core.persistence.KeysetListing
import io.projectmagnest.core.persistence.SortKey
import io.projectmagnest.core.users.adapter.outbound.persistence.jooq.tables.references.APP_USER
import io.projectmagnest.core.users.adapter.outbound.persistence.jooq.tables.references.ONE_TIME_LINK
import io.projectmagnest.core.users.adapter.outbound.persistence.jooq.tables.references.USER_ROLE
import io.projectmagnest.core.users.api.UserId
import io.projectmagnest.core.users.application.port.InvitationRepository
import io.projectmagnest.core.users.domain.Invitation
import io.projectmagnest.core.users.domain.InvitationSummary
import org.jooq.Condition
import org.jooq.DSLContext
import org.jooq.impl.DSL
import org.springframework.stereotype.Repository
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.UUID

/** Invitations in `users.one_time_link` (kind `invitation`, no `user_id`). */
@Repository
class JooqInvitationRepository(
    private val dsl: DSLContext,
) : InvitationRepository {
    /** Newest first; index `one_time_link_open_invitation_idx`. */
    private val openInvitations =
        KeysetListing(
            "admin-invitations",
            SortKey.timestamp("created-at", ONE_TIME_LINK.CREATED_AT).desc(),
            SortKey.uuid("id", ONE_TIME_LINK.ID).desc(),
        )

    override fun insert(invitation: Invitation) {
        dsl
            .insertInto(ONE_TIME_LINK)
            .set(ONE_TIME_LINK.ID, invitation.id)
            .set(ONE_TIME_LINK.KIND, INVITATION)
            .set(ONE_TIME_LINK.TOKEN_HASH, invitation.tokenHash)
            .set(ONE_TIME_LINK.TOKEN_START, invitation.tokenStart)
            .set(ONE_TIME_LINK.CREATED_BY, invitation.createdBy.value)
            .set(ONE_TIME_LINK.CREATED_AT, invitation.createdAt.utc())
            .set(ONE_TIME_LINK.EXPIRES_AT, invitation.expiresAt.utc())
            .execute()
    }

    override fun listOpen(
        request: PageRequest,
        now: Instant,
    ): Page<InvitationSummary> =
        openInvitations
            .fetch(request) { keyColumns ->
                dsl
                    .select(
                        listOf(
                            ONE_TIME_LINK.ID,
                            ONE_TIME_LINK.TOKEN_START,
                            ONE_TIME_LINK.CREATED_AT,
                            ONE_TIME_LINK.EXPIRES_AT,
                            ONE_TIME_LINK.CREATED_BY,
                            APP_USER.DISPLAY_NAME,
                        ) + keyColumns,
                    ).from(ONE_TIME_LINK)
                    .join(APP_USER)
                    .on(APP_USER.ID.eq(ONE_TIME_LINK.CREATED_BY))
                    .where(open(now))
            }.map { record ->
                InvitationSummary(
                    id = record.get(ONE_TIME_LINK.ID)!!,
                    tokenStart = record.get(ONE_TIME_LINK.TOKEN_START)!!,
                    createdAt = record.get(ONE_TIME_LINK.CREATED_AT)!!.toInstant(),
                    expiresAt = record.get(ONE_TIME_LINK.EXPIRES_AT)!!.toInstant(),
                    createdBy = UserId(record.get(ONE_TIME_LINK.CREATED_BY)!!),
                    createdByName = record.get(APP_USER.DISPLAY_NAME)!!,
                )
            }

    override fun cancel(
        id: UUID,
        now: Instant,
    ): Boolean =
        dsl
            .update(ONE_TIME_LINK)
            .set(ONE_TIME_LINK.CANCELLED_AT, now.utc())
            .where(ONE_TIME_LINK.ID.eq(id))
            .and(open(now))
            .execute() == 1

    override fun cancelAllBy(
        admin: UserId,
        now: Instant,
    ): Int =
        dsl
            .update(ONE_TIME_LINK)
            .set(ONE_TIME_LINK.CANCELLED_AT, now.utc())
            .where(ONE_TIME_LINK.CREATED_BY.eq(admin.value))
            .and(open(now))
            .execute()

    override fun findOpenCreator(
        tokenHash: ByteArray,
        now: Instant,
    ): UserId? =
        dsl
            .select(ONE_TIME_LINK.CREATED_BY)
            .from(ONE_TIME_LINK)
            .where(ONE_TIME_LINK.TOKEN_HASH.eq(tokenHash))
            .and(open(now))
            .and(creatorIsActiveAdmin())
            .fetchOne(ONE_TIME_LINK.CREATED_BY)
            ?.let(::UserId)

    override fun use(
        tokenHash: ByteArray,
        now: Instant,
    ): UserId? =
        dsl
            .update(ONE_TIME_LINK)
            .set(ONE_TIME_LINK.USED_AT, now.utc())
            .where(ONE_TIME_LINK.TOKEN_HASH.eq(tokenHash))
            .and(open(now))
            .and(creatorIsActiveAdmin())
            .returning(ONE_TIME_LINK.CREATED_BY)
            .fetchOne(ONE_TIME_LINK.CREATED_BY)
            ?.let(::UserId)

    private fun open(now: Instant): Condition =
        ONE_TIME_LINK.KIND
            .eq(INVITATION)
            .and(ONE_TIME_LINK.USED_AT.isNull)
            .and(ONE_TIME_LINK.CANCELLED_AT.isNull)
            .and(ONE_TIME_LINK.EXPIRES_AT.gt(now.utc()))

    private fun creatorIsActiveAdmin(): Condition =
        DSL.exists(
            dsl
                .selectOne()
                .from(APP_USER)
                .join(USER_ROLE)
                .on(USER_ROLE.USER_ID.eq(APP_USER.ID))
                .where(APP_USER.ID.eq(ONE_TIME_LINK.CREATED_BY))
                .and(USER_ROLE.ROLE.eq(ADMIN))
                .and(APP_USER.DISABLED_AT.isNull)
                .and(APP_USER.DELETED_AT.isNull),
        )

    private fun Instant.utc(): OffsetDateTime = atOffset(ZoneOffset.UTC)

    private companion object {
        const val INVITATION = "invitation"
        const val ADMIN = "admin"
    }
}
