package io.projectmagnest.core.users.adapter.outbound.persistence

import io.projectmagnest.core.users.adapter.outbound.persistence.jooq.tables.references.APP_USER
import io.projectmagnest.core.users.adapter.outbound.persistence.jooq.tables.references.SERVER_SETTING
import io.projectmagnest.core.users.adapter.outbound.persistence.jooq.tables.references.USER_ROLE
import io.projectmagnest.core.users.api.Role
import io.projectmagnest.core.users.api.UserId
import io.projectmagnest.core.users.application.port.UserRepository
import io.projectmagnest.core.users.domain.AccountTakenException
import io.projectmagnest.core.users.domain.DisplayName
import io.projectmagnest.core.users.domain.EmailAddress
import io.projectmagnest.core.users.domain.NamesInUse
import io.projectmagnest.core.users.domain.StoredCredentials
import io.projectmagnest.core.users.domain.User
import io.projectmagnest.core.users.domain.Username
import org.jooq.Condition
import org.jooq.DSLContext
import org.jooq.Record4
import org.jooq.impl.DSL
import org.jooq.impl.DSL.lower
import org.jooq.impl.DSL.selectOne
import org.springframework.dao.DuplicateKeyException
import org.springframework.stereotype.Repository
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.UUID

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
        try {
            insertAccount(user, passwordHash)
        } catch (exception: DuplicateKeyException) {
            // Another request took the username or email address since the caller checked (unique indexes).
            val message = exception.mostSpecificCause.message.orEmpty()
            throw AccountTakenException.of(
                usernameTaken = USERNAME_INDEX in message,
                emailTaken = EMAIL_INDEX in message,
            ) ?: exception
        }
    }

    private fun insertAccount(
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
            // CORE-IMG-15: a new account starts with the server's size and quality of that moment.
            .set(
                APP_USER.IMAGE_MAX_SIDE,
                DSL.field(DSL.select(SERVER_SETTING.DEFAULT_IMAGE_MAX_SIDE).from(SERVER_SETTING)),
            ).set(
                APP_USER.IMAGE_QUALITY,
                DSL.field(DSL.select(SERVER_SETTING.DEFAULT_IMAGE_QUALITY).from(SERVER_SETTING)),
            ).execute()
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

    override fun findActiveByUsername(username: String): User? =
        dsl
            .select(APP_USER.ID)
            .from(APP_USER)
            .where(lower(APP_USER.USERNAME).eq(username.lowercase()))
            .fetchOne(APP_USER.ID)
            ?.let { findActive(UserId(it)) }

    override fun findActiveAdmins(): List<User> =
        dsl
            .select(USER_ROLE.USER_ID)
            .from(USER_ROLE)
            .where(USER_ROLE.ROLE.eq(Role.ADMIN.dbValue()))
            .fetch(USER_ROLE.USER_ID)
            .mapNotNull { id -> id?.let { findActive(UserId(it)) } }

    override fun findCredentials(id: UserId): StoredCredentials? =
        dsl
            .select(APP_USER.ID, APP_USER.PASSWORD_HASH, APP_USER.DISABLED_AT, APP_USER.DELETED_AT)
            .from(APP_USER)
            .where(APP_USER.ID.eq(id.value))
            .fetchOne { record -> record.toCredentials() }

    override fun updatePasswordHash(
        id: UserId,
        passwordHash: String,
    ) {
        dsl
            .update(APP_USER)
            .set(APP_USER.PASSWORD_HASH, passwordHash)
            .where(APP_USER.ID.eq(id.value))
            .execute()
    }

    override fun namesInUse(
        username: String,
        email: String?,
    ): NamesInUse {
        fun anyWith(condition: Condition) = DSL.exists(selectOne().from(APP_USER).where(condition))
        val usernameInUse = anyWith(lower(APP_USER.USERNAME).eq(username.lowercase()))
        val emailInUse = email?.let { anyWith(lower(APP_USER.EMAIL).eq(it.lowercase())) } ?: DSL.falseCondition()
        val row = dsl.select(DSL.field(usernameInUse), DSL.field(emailInUse)).fetchSingle()
        return NamesInUse(username = row.value1() == true, email = row.value2() == true)
    }

    override fun findCredentialsByLogin(login: String): StoredCredentials? {
        val lowered = login.lowercase()
        return dsl
            .select(APP_USER.ID, APP_USER.PASSWORD_HASH, APP_USER.DISABLED_AT, APP_USER.DELETED_AT)
            .from(APP_USER)
            // Usernames cannot contain @, so a login matches at most one account (both are unique ignoring case).
            .where(lower(APP_USER.USERNAME).eq(lowered))
            .or(lower(APP_USER.EMAIL).eq(lowered))
            .fetchOne { record -> record.toCredentials() }
    }

    private companion object {
        const val USERNAME_INDEX = "app_user_username_key"
        const val EMAIL_INDEX = "app_user_email_key"
    }
}

private fun Record4<UUID?, String?, OffsetDateTime?, OffsetDateTime?>.toCredentials() =
    StoredCredentials(
        userId = UserId(value1()!!),
        passwordHash = value2()!!,
        active = value3() == null && value4() == null,
    )

private fun Role.dbValue(): String = name.lowercase()

private fun roleOf(value: String): Role = Role.valueOf(value.uppercase())
