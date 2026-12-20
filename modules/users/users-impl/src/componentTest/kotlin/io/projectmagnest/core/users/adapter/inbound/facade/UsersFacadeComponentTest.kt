package io.projectmagnest.core.users.adapter.inbound.facade

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldStartWith
import io.projectmagnest.core.testing.ComponentTest
import io.projectmagnest.core.users.adapter.outbound.crypto.Argon2PasswordHasher
import io.projectmagnest.core.users.api.NewAccount
import io.projectmagnest.core.users.api.Role
import io.projectmagnest.core.users.api.UserId
import io.projectmagnest.core.users.api.UsersFacade
import io.projectmagnest.core.users.domain.AdminExistsException
import org.jooq.DSLContext
import org.jooq.impl.DSL
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import java.util.UUID

@ComponentTest
@Tag("CORE-START-3")
class UsersFacadeComponentTest(
    @Autowired private val users: UsersFacade,
    @Autowired private val dsl: DSLContext,
    @Autowired private val hasher: Argon2PasswordHasher,
) {
    @AfterEach
    fun cleanUp() {
        dsl.execute("DELETE FROM users.app_user")
    }

    @Test
    fun `the first admin is stored with both roles and an Argon2id hash`() {
        // when
        val admin = users.createFirstAdmin(NewAccount("Robin", "Robin K.", "secret", "Robin@Example.com"))

        // then
        users.findActiveUser(admin.id) shouldBe admin
        admin.roles shouldBe setOf(Role.ADMIN, Role.MEMBER)
        val hash =
            dsl
                .select(DSL.field("password_hash", String::class.java))
                .from("users.app_user")
                .where(DSL.field("id", UUID::class.java).eq(admin.id.value))
                .fetchSingle()
                .value1()
        hash shouldStartWith "\$argon2id\$"
        hasher.matches("secret", hash) shouldBe true
    }

    @Test
    fun `a second first admin is refused`() {
        users.createFirstAdmin(NewAccount("robin", "Robin", "secret", null))

        shouldThrow<AdminExistsException> { users.createFirstAdmin(NewAccount("other", "Other", "secret", null)) }
    }

    @Test
    fun `username and email are unique ignoring case`() {
        // given
        users.createFirstAdmin(NewAccount("Robin", "Robin", "secret", "Robin@Example.com"))

        // then: the database itself refuses another account with the same login in other case
        shouldThrow<org.springframework.dao.DuplicateKeyException> {
            dsl.execute(
                "INSERT INTO users.app_user (id, username, display_name, password_hash, created_at) " +
                    "VALUES (gen_random_uuid(), 'robin', 'x', 'x', now())",
            )
        }
        shouldThrow<org.springframework.dao.DuplicateKeyException> {
            dsl.execute(
                "INSERT INTO users.app_user (id, username, email, display_name, password_hash, created_at) " +
                    "VALUES (gen_random_uuid(), 'other', 'robin@example.COM', 'x', 'x', now())",
            )
        }
    }

    @Test
    fun `disabled and unknown users are not active`() {
        // given
        val admin = users.createFirstAdmin(NewAccount("robin", "Robin", "secret", null))
        dsl.execute("UPDATE users.app_user SET disabled_at = now() WHERE id = ?", admin.id.value)

        // then
        users.findActiveUser(admin.id).shouldBeNull()
        users.findActiveUser(UserId(UUID.randomUUID())).shouldBeNull()
    }

    @Test
    @Tag("CORE-AUTH-1")
    fun `signing in works with username or email in any case`() {
        // given
        val admin = users.createFirstAdmin(NewAccount("Robin", "Robin", "secret", "Robin@Example.com"))

        // then
        users.checkPassword("ROBIN", "secret") shouldBe admin
        users.checkPassword("robin@EXAMPLE.com", "secret") shouldBe admin
        users.checkPassword("robin", "wrong").shouldBeNull()
        users.checkPassword("nobody", "secret").shouldBeNull()
        users.findAccountId("robin@example.com") shouldBe admin.id
        users.findAccountId("nobody").shouldBeNull()
    }

    @Test
    @Tag("CORE-AUTH-1")
    fun `disabled and deleted accounts cannot sign in`() {
        // given
        val admin = users.createFirstAdmin(NewAccount("robin", "Robin", "secret", null))

        // when disabled
        dsl.execute("UPDATE users.app_user SET disabled_at = now() WHERE id = ?", admin.id.value)
        // then
        users.checkPassword("robin", "secret").shouldBeNull()

        // when deleted
        dsl.execute("UPDATE users.app_user SET disabled_at = NULL, deleted_at = now() WHERE id = ?", admin.id.value)
        // then
        users.checkPassword("robin", "secret").shouldBeNull()
        users.findAccountId("robin") shouldBe admin.id
    }

    @Test
    @Tag("CORE-AUTH-9")
    fun `a changed password is stored as a new hash`() {
        // given
        val admin = users.createFirstAdmin(NewAccount("robin", "Robin", "old", null))

        // when
        users.changePassword(admin.id, "new password")

        // then
        users.verifyPassword(admin.id, "new password") shouldBe true
        users.verifyPassword(admin.id, "old") shouldBe false
        users.checkPassword("robin", "new password") shouldBe admin
    }
}
