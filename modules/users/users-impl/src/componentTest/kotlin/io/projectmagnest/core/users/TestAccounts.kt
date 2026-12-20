package io.projectmagnest.core.users

import io.projectmagnest.core.users.adapter.outbound.persistence.jooq.tables.references.APP_USER
import io.projectmagnest.core.users.adapter.outbound.persistence.jooq.tables.references.USER_ROLE
import io.projectmagnest.core.users.api.AccountPrincipal
import io.projectmagnest.core.users.api.Role
import io.projectmagnest.core.users.api.UserId
import io.projectmagnest.core.users.api.UserSummary
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken
import org.springframework.security.core.authority.SimpleGrantedAuthority
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication
import org.springframework.test.web.servlet.request.RequestPostProcessor
import java.time.OffsetDateTime
import java.time.ZoneOffset

/** The principal auth would put into the security context; auth itself is not part of users' component tests. */
data class TestAccount(
    override val userId: UserId,
    override val isAdmin: Boolean,
) : AccountPrincipal

/** Signs a MockMvc request in as [user], with the authorities auth would give (`ROLE_ADMIN`, `ROLE_MEMBER`). */
fun signedInAs(user: UserSummary): RequestPostProcessor {
    val admin = user.roles.any { it.name == "ADMIN" }
    val authorities = user.roles.map { SimpleGrantedAuthority("ROLE_${it.name}") }
    return authentication(
        UsernamePasswordAuthenticationToken.authenticated(TestAccount(user.id, admin), null, authorities),
    )
}

/** The elements of a JSON array (Jackson 3's `JsonNode` is no Kotlin `Iterable` of its elements). */
fun tools.jackson.databind.JsonNode.elementsList(): List<tools.jackson.databind.JsonNode> =
    (0 until size()).map {
        get(it)
    }

/** Adds an account directly in the database, password hash "x", joined on 2 Nov 2026. */
fun org.jooq.DSLContext.insertUser(
    username: String,
    displayName: String,
    admin: Boolean = false,
    disabled: Boolean = false,
): UserSummary {
    val id = java.util.UUID.randomUUID()
    insertInto(APP_USER)
        .set(APP_USER.ID, id)
        .set(APP_USER.USERNAME, username)
        .set(APP_USER.DISPLAY_NAME, displayName)
        .set(APP_USER.PASSWORD_HASH, "x")
        .set(APP_USER.CREATED_AT, OffsetDateTime.of(2026, 11, 2, 9, 0, 0, 0, ZoneOffset.UTC))
        .set(APP_USER.DISABLED_AT, if (disabled) OffsetDateTime.now(ZoneOffset.UTC) else null)
        .execute()
    val roles = if (admin) setOf(Role.ADMIN, Role.MEMBER) else setOf(Role.MEMBER)
    roles.forEach {
        insertInto(USER_ROLE)
            .set(USER_ROLE.USER_ID, id)
            .set(USER_ROLE.ROLE, it.name.lowercase())
            .execute()
    }
    return UserSummary(UserId(id), username, displayName, roles)
}
