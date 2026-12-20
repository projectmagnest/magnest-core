package io.projectmagnest.core.users.adapter.outbound.persistence

import io.projectmagnest.core.common.paging.Page
import io.projectmagnest.core.common.paging.PageRequest
import io.projectmagnest.core.persistence.KeysetListing
import io.projectmagnest.core.persistence.SortKey
import io.projectmagnest.core.users.adapter.outbound.persistence.jooq.tables.references.APP_USER
import io.projectmagnest.core.users.adapter.outbound.persistence.jooq.tables.references.USER_ROLE
import io.projectmagnest.core.users.api.Role
import io.projectmagnest.core.users.api.UserId
import io.projectmagnest.core.users.application.port.UserAdministrationRepository
import io.projectmagnest.core.users.domain.Deletion
import io.projectmagnest.core.users.domain.ManagedUser
import io.projectmagnest.core.users.domain.UserCounts
import io.projectmagnest.core.users.domain.UserListing
import io.projectmagnest.core.users.domain.UserSearch
import io.projectmagnest.core.users.domain.UserStatus
import org.jooq.Condition
import org.jooq.DSLContext
import org.jooq.Record
import org.jooq.impl.DSL
import org.jooq.impl.DSL.lower
import org.springframework.stereotype.Repository
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.UUID

/** `users.app_user` and `users.user_role` as admins manage them. */
@Repository
class JooqUserAdministrationRepository(
    private val dsl: DSLContext,
) : UserAdministrationRepository {
    /** By display name ignoring case, then id; index `app_user_current_by_name_idx`. */
    private val currentUsers =
        KeysetListing(
            "admin-users",
            SortKey.string("name", lower(APP_USER.DISPLAY_NAME)),
            SortKey.uuid("id", APP_USER.ID),
        )

    /** Newest deletion first, then id; index `app_user_deleted_idx`. */
    private val deletedUsers =
        KeysetListing(
            "admin-users-deleted",
            SortKey.timestamp("deleted-at", APP_USER.DELETED_AT, nullsExcludedByFilter = true).desc(),
            SortKey.uuid("id", APP_USER.ID).desc(),
        )

    override fun lockAdministration() {
        dsl.select(DSL.field("pg_advisory_xact_lock({0})", Any::class.java, ADMINISTRATION_LOCK)).fetch()
    }

    override fun list(
        listing: UserListing,
        search: UserSearch?,
        request: PageRequest,
        deletedAfter: Instant,
    ): Page<ManagedUser> {
        val (keyset, condition) =
            when (listing) {
                UserListing.CURRENT -> currentUsers to APP_USER.DELETED_AT.isNull
                UserListing.DELETED -> deletedUsers to APP_USER.DELETED_AT.gt(deletedAfter.utc())
            }
        // The time limit of deleted accounts moves with the clock; the cursor stays valid across it, as rows may
        // leave a list between parts anyway.
        val page =
            keyset.fetch(request, mapOf("q" to search?.text)) { keyColumns ->
                dsl
                    .select(COLUMNS + keyColumns)
                    .from(APP_USER)
                    .where(condition)
                    .and(search?.let(::matches) ?: DSL.noCondition())
            }
        val roles = rolesOf(page.items.map { it.get(APP_USER.ID)!! })
        return page.map { it.toManagedUser(roles) }
    }

    override fun counts(deletedAfter: Instant): UserCounts {
        val row =
            dsl
                .select(
                    DSL.count().filterWhere(APP_USER.DELETED_AT.isNull),
                    DSL.count().filterWhere(APP_USER.DELETED_AT.gt(deletedAfter.utc())),
                ).from(APP_USER)
                .fetchSingle()
        return UserCounts(current = row.value1(), deleted = row.value2())
    }

    override fun find(id: UserId): ManagedUser? =
        dsl
            .select(COLUMNS)
            .from(APP_USER)
            .where(APP_USER.ID.eq(id.value))
            .fetchOne()
            ?.toManagedUser(rolesOf(listOf(id.value)))

    override fun countActiveAdmins(): Int =
        dsl.fetchCount(
            dsl
                .selectOne()
                .from(APP_USER)
                .join(USER_ROLE)
                .on(USER_ROLE.USER_ID.eq(APP_USER.ID))
                .where(USER_ROLE.ROLE.eq(ADMIN))
                .and(APP_USER.DISABLED_AT.isNull)
                .and(APP_USER.DELETED_AT.isNull),
        )

    override fun grantAdmin(id: UserId) {
        dsl
            .insertInto(USER_ROLE)
            .set(USER_ROLE.USER_ID, id.value)
            .set(USER_ROLE.ROLE, ADMIN)
            .onConflictDoNothing()
            .execute()
    }

    override fun revokeAdmin(id: UserId) {
        dsl
            .deleteFrom(USER_ROLE)
            .where(USER_ROLE.USER_ID.eq(id.value))
            .and(USER_ROLE.ROLE.eq(ADMIN))
            .execute()
    }

    override fun setDisabledAt(
        id: UserId,
        at: Instant?,
    ) {
        dsl
            .update(APP_USER)
            .set(APP_USER.DISABLED_AT, at?.utc())
            .where(APP_USER.ID.eq(id.value))
            .execute()
    }

    override fun recordUse(
        id: UserId,
        at: Instant,
    ) {
        dsl
            .update(APP_USER)
            .set(APP_USER.LAST_USED_AT, at.utc())
            .where(APP_USER.ID.eq(id.value))
            .and(APP_USER.LAST_USED_AT.isNull.or(APP_USER.LAST_USED_AT.lt(at.utc())))
            .execute()
    }

    private fun rolesOf(ids: List<UUID>): Map<UUID, Set<Role>> =
        if (ids.isEmpty()) {
            emptyMap()
        } else {
            dsl
                .select(USER_ROLE.USER_ID, USER_ROLE.ROLE)
                .from(USER_ROLE)
                .where(USER_ROLE.USER_ID.`in`(ids))
                .fetchGroups(USER_ROLE.USER_ID, USER_ROLE.ROLE)
                .map { (id, roles) -> id!! to roles.map { Role.valueOf(it!!.uppercase()) }.toSet() }
                .toMap()
        }

    private companion object {
        const val ADMIN = "admin"

        /** Any fixed number; only this repository takes this transaction-scoped advisory lock. */
        const val ADMINISTRATION_LOCK = 0x7573_6572_7341_646DL

        val COLUMNS =
            listOf(
                APP_USER.ID,
                APP_USER.USERNAME,
                APP_USER.DISPLAY_NAME,
                APP_USER.CREATED_AT,
                APP_USER.DISABLED_AT,
                APP_USER.DELETED_AT,
                APP_USER.LAST_USED_AT,
                APP_USER.DELETED_BY,
                DELETED_BY_NAME,
            )
    }
}

private val DELETER = APP_USER.`as`("deleter")

/** The deleting admin's current display name; the one stored with the deletion once that admin is removed. */
private val DELETED_BY_NAME =
    DSL
        .coalesce(
            DSL.field(
                DSL.select(DELETER.DISPLAY_NAME).from(DELETER).where(DELETER.ID.eq(APP_USER.DELETED_BY)),
            ),
            APP_USER.DELETED_BY_NAME,
        ).`as`("deleted_by_name_now")

/** Part of the display name or the username, ignoring case. Small lists: no index needed for this filter. */
private fun matches(search: UserSearch): Condition {
    val pattern = search.containsPattern()
    return lower(APP_USER.DISPLAY_NAME)
        .like(pattern, '\\')
        .or(lower(APP_USER.USERNAME).like(pattern, '\\'))
}

private fun Record.toManagedUser(roles: Map<UUID, Set<Role>>): ManagedUser {
    val id = get(APP_USER.ID)!!
    return ManagedUser(
        id = UserId(id),
        username = get(APP_USER.USERNAME)!!,
        displayName = get(APP_USER.DISPLAY_NAME)!!,
        roles = roles[id] ?: setOf(Role.MEMBER),
        status =
            when {
                get(APP_USER.DELETED_AT) != null -> UserStatus.DELETED
                get(APP_USER.DISABLED_AT) != null -> UserStatus.DISABLED
                else -> UserStatus.ACTIVE
            },
        joinedAt = get(APP_USER.CREATED_AT)!!.toInstant(),
        lastUsedAt = get(APP_USER.LAST_USED_AT)?.toInstant(),
        deletion =
            get(APP_USER.DELETED_AT)?.let { deletedAt ->
                Deletion(
                    deletedAt = deletedAt.toInstant(),
                    deletedBy = UserId(get(APP_USER.DELETED_BY)!!),
                    deletedByName = get(DELETED_BY_NAME) ?: "",
                )
            },
    )
}

private fun Instant.utc(): OffsetDateTime = atOffset(ZoneOffset.UTC)
