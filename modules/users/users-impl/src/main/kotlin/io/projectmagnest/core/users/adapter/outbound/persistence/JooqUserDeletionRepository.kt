package io.projectmagnest.core.users.adapter.outbound.persistence

import io.projectmagnest.core.users.adapter.outbound.persistence.jooq.tables.references.APP_USER
import io.projectmagnest.core.users.api.UserId
import io.projectmagnest.core.users.application.port.UserDeletionRepository
import org.jooq.DSLContext
import org.springframework.stereotype.Repository
import java.time.Instant
import java.time.ZoneOffset

/** Deleted accounts in `users.app_user`; removing a row also removes its roles, links and notices (cascade). */
@Repository
class JooqUserDeletionRepository(
    private val dsl: DSLContext,
) : UserDeletionRepository {
    override fun markDeleted(
        id: UserId,
        at: Instant,
        by: UserId,
        byName: String,
    ) {
        dsl
            .update(APP_USER)
            .set(APP_USER.DELETED_AT, at.atOffset(ZoneOffset.UTC))
            .set(APP_USER.DELETED_BY, by.value)
            .set(APP_USER.DELETED_BY_NAME, byName)
            .where(APP_USER.ID.eq(id.value))
            .execute()
    }

    override fun clearDeletion(id: UserId) {
        dsl
            .update(APP_USER)
            .setNull(APP_USER.DELETED_AT)
            .setNull(APP_USER.DELETED_BY)
            .setNull(APP_USER.DELETED_BY_NAME)
            .where(APP_USER.ID.eq(id.value))
            .execute()
    }

    override fun findDeletedBefore(
        before: Instant,
        limit: Int,
    ): List<UserId> =
        dsl
            .select(APP_USER.ID)
            .from(APP_USER)
            .where(APP_USER.DELETED_AT.lt(before.atOffset(ZoneOffset.UTC)))
            .orderBy(APP_USER.DELETED_AT, APP_USER.ID)
            .limit(limit)
            .fetch { UserId(it.value1()!!) }

    override fun delete(id: UserId) {
        dsl.deleteFrom(APP_USER).where(APP_USER.ID.eq(id.value)).execute()
    }
}
