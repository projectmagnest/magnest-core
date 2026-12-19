package io.projectmagnest.core.users.adapter.outbound.persistence

import io.projectmagnest.core.users.adapter.outbound.persistence.jooq.tables.references.APP_USER
import io.projectmagnest.core.users.adapter.outbound.persistence.jooq.tables.references.USER_ROLE
import io.projectmagnest.core.users.api.Role
import io.projectmagnest.core.users.api.UserId
import io.projectmagnest.core.users.application.port.UserRepository
import io.projectmagnest.core.users.domain.DisplayName
import io.projectmagnest.core.users.domain.EmailAddress
import io.projectmagnest.core.users.domain.User
import io.projectmagnest.core.users.domain.Username
import org.jooq.DSLContext
import org.springframework.stereotype.Repository
import java.time.ZoneOffset

@Repository
class JooqUserRepository(
    private val dsl: DSLContext,
) : UserRepository {
    override fun anyAdminExists(): Boolean =
        dsl.fetchExists(
            dsl
                .selectOne()
                .from(USER_ROLE)
                .join(APP_USER)
                .on(APP_USER.ID.eq(USER_ROLE.USER_ID))
                .where(USER_ROLE.ROLE.eq(Role.ADMIN.dbValue()))
                .and(APP_USER.DELETED_AT.isNull),
        )

    override fun insert(
        user: User,
        passwordHash: String,
    ) {
        dsl
            .insertInto(APP_USER)
            .set(APP_USER.ID, user.id.value)
            .set(APP_USER.USERNAME, user.username.value)
            .set(APP_USER.EMAIL, user.email?.value)
            .set(APP_USER.DISPLAY_NAME, user.displayName.value)
            .set(APP_USER.PASSWORD_HASH, passwordHash)
            .set(APP_USER.CREATED_AT, user.createdAt.atOffset(ZoneOffset.UTC))
            .execute()
        user.roles.forEach { role ->
            dsl
                .insertInto(USER_ROLE)
                .set(USER_ROLE.USER_ID, user.id.value)
                .set(USER_ROLE.ROLE, role.dbValue())
                .execute()
        }
    }

    override fun findActive(id: UserId): User? {
        val record =
            dsl
                .selectFrom(APP_USER)
                .where(APP_USER.ID.eq(id.value))
                .and(APP_USER.DISABLED_AT.isNull)
                .and(APP_USER.DELETED_AT.isNull)
                .fetchOne() ?: return null
        val roles =
            dsl
                .select(USER_ROLE.ROLE)
                .from(USER_ROLE)
                .where(USER_ROLE.USER_ID.eq(id.value))
                .fetch(USER_ROLE.ROLE)
                .mapNotNull { it?.let(::roleOf) }
                .toSet()
        return User(
            id = UserId(record.id),
            username = Username.of(record.username),
            displayName = DisplayName.of(record.displayName),
            email = EmailAddress.ofOptional(record.email),
            roles = roles,
            createdAt = record.createdAt.toInstant(),
        )
    }

    private fun Role.dbValue(): String = name.lowercase()

    private fun roleOf(value: String): Role = Role.valueOf(value.uppercase())
}
