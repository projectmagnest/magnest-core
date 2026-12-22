package io.projectmagnest.core.users.adapter.inbound.rest

import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.projectmagnest.core.testing.ComponentTest
import io.projectmagnest.core.users.FakePasswordConfirmation
import io.projectmagnest.core.users.adapter.outbound.persistence.jooq.tables.references.APP_USER
import io.projectmagnest.core.users.api.UserSummary
import io.projectmagnest.core.users.api.UsersFacade
import io.projectmagnest.core.users.insertUser
import io.projectmagnest.core.users.signedInAs
import org.jooq.DSLContext
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.MediaType
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.ResultActionsDsl
import org.springframework.test.web.servlet.get
import org.springframework.test.web.servlet.patch
import org.springframework.test.web.servlet.put
import java.time.OffsetDateTime
import java.time.ZoneOffset

@ComponentTest
@Tag("CORE-USER-11")
class ProfileComponentTest(
    @Autowired private val mockMvc: MockMvc,
    @Autowired private val users: UsersFacade,
    @Autowired private val passwords: FakePasswordConfirmation,
    @Autowired private val dsl: DSLContext,
) {
    private lateinit var mark: UserSummary

    @BeforeEach
    fun users() {
        mark = dsl.insertUser("mark", "Mark")
    }

    @AfterEach
    fun cleanUp() {
        passwords.wrong.clear()
        passwords.blockAfter = Int.MAX_VALUE
        dsl.execute("DELETE FROM users.app_user")
    }

    private fun email(
        email: String?,
        password: String,
    ): ResultActionsDsl =
        mockMvc.put("/api/v1/users/me/email") {
            with(signedInAs(mark))
            with(csrf())
            contentType = MediaType.APPLICATION_JSON
            content = """{"email":${email?.let { "\"$it\"" } ?: "null"},"password":"$password"}"""
        }

    private fun emailOf(user: UserSummary) =
        dsl
            .select(APP_USER.EMAIL)
            .from(APP_USER)
            .where(APP_USER.ID.eq(user.id.value))
            .fetchSingle()
            .value1()

    @Test
    fun `a member sees their profile and changes the display name at any time, the username never`() {
        mockMvc.get("/api/v1/users/me/profile") { with(signedInAs(mark)) }.andExpect {
            status { isOk() }
            jsonPath("$.username") { value("mark") }
            jsonPath("$.displayName") { value("Mark") }
        }

        mockMvc
            .patch("/api/v1/users/me/profile") {
                with(signedInAs(mark))
                with(csrf())
                contentType = MediaType.APPLICATION_JSON
                content = """{"displayName":"  Mark Lysenko ","username":"marcus"}"""
            }.andExpect {
                status { isOk() }
                jsonPath("$.displayName") { value("Mark Lysenko") }
                jsonPath("$.username") { value("mark") }
            }
        users.findActiveUser(mark.id)?.displayName shouldBe "Mark Lysenko"
        mockMvc
            .patch("/api/v1/users/me/profile") {
                with(signedInAs(mark))
                with(csrf())
                contentType = MediaType.APPLICATION_JSON
                content = """{"displayName":"  "}"""
            }.andExpect { jsonPath("$.code") { value("users.display-name-invalid") } }
        mockMvc.get("/api/v1/users/me/profile").andExpect { status { isUnauthorized() } }
    }

    @Test
    fun `adding, changing and removing the email address needs the password, and a wrong one changes nothing`() {
        email("mark@example.com", "wrong").andExpect {
            status { isUnprocessableContent() }
            jsonPath("$.code") { value("users.wrong-password") }
        }
        emailOf(mark) shouldBe null
        passwords.wrong shouldHaveSize 1

        email(" mark@example.com ", "pw").andExpect { jsonPath("$.email") { value("mark@example.com") } }
        users.findAccountId("MARK@example.com") shouldBe mark.id
        email("mark@studio.example", "pw").andExpect { jsonPath("$.email") { value("mark@studio.example") } }
        email("mark@other.example", "wrong").andExpect { jsonPath("$.code") { value("users.wrong-password") } }
        emailOf(mark) shouldBe "mark@studio.example"

        email(null, "pw").andExpect {
            status { isOk() }
            jsonPath("$.email") { value(null as Any?) }
        }
        emailOf(mark) shouldBe null
    }

    @Test
    fun `an address of another account is taken, which only the right password reveals, and a bad one is not checked`() {
        val ira = dsl.insertUser("ira", "Ira")
        dsl
            .update(APP_USER)
            .set(APP_USER.EMAIL, "ira@example.com")
            .where(APP_USER.ID.eq(ira.id.value))
            .execute()
        // deleted accounts keep their address for 30 days
        dsl
            .update(APP_USER)
            .set(APP_USER.DELETED_AT, OffsetDateTime.now(ZoneOffset.UTC))
            .where(APP_USER.ID.eq(ira.id.value))
            .execute()

        email("IRA@example.com", "wrong").andExpect { jsonPath("$.code") { value("users.wrong-password") } }
        email("IRA@example.com", "pw").andExpect {
            status { isConflict() }
            jsonPath("$.code") { value("users.email-taken") }
        }
        passwords.wrong.clear()
        email("not an address", "wrong").andExpect { jsonPath("$.code") { value("users.email-invalid") } }
        passwords.wrong.shouldBeEmpty()
    }

    @Test
    fun `while the account has to wait after wrong passwords, nothing is checked`() {
        passwords.blockAfter = 1
        email("mark@example.com", "wrong")

        email("mark@example.com", "pw").andExpect {
            status { isTooManyRequests() }
            jsonPath("$.code") { value("auth.too-many-attempts") }
        }
        emailOf(mark) shouldBe null
    }
}

@ComponentTest
@Tag("CORE-IMG-3")
@Tag("CORE-IMG-14")
class ImageSaveModeComponentTest(
    @Autowired private val mockMvc: MockMvc,
    @Autowired private val dsl: DSLContext,
) {
    @AfterEach
    fun cleanUp() {
        dsl.execute("DELETE FROM users.app_user")
    }

    @Test
    fun `the save popup starts with compressed and then remembers the user's last choice`() {
        val mark = dsl.insertUser("mark", "Mark")
        val other = dsl.insertUser("anna", "Anna")
        mockMvc.get("/api/v1/users/me/profile") { with(signedInAs(mark)) }.andExpect {
            jsonPath("$.imageSaveMode") { value("compressed") }
        }

        mockMvc
            .put("/api/v1/users/me/image-save-mode") {
                with(signedInAs(mark))
                with(csrf())
                contentType = MediaType.APPLICATION_JSON
                content = """{"imageSaveMode":"original"}"""
            }.andExpect {
                status { isOk() }
                jsonPath("$.imageSaveMode") { value("original") }
            }

        mockMvc.get("/api/v1/users/me/profile") { with(signedInAs(mark)) }.andExpect {
            jsonPath("$.imageSaveMode") { value("original") }
        }
        mockMvc.get("/api/v1/users/me/profile") { with(signedInAs(other)) }.andExpect {
            jsonPath("$.imageSaveMode") { value("compressed") }
        }
        mockMvc
            .put("/api/v1/users/me/image-save-mode") {
                with(signedInAs(mark))
                with(csrf())
                contentType = MediaType.APPLICATION_JSON
                content = """{"imageSaveMode":"prompt"}"""
            }.andExpect { status { isBadRequest() } }
    }
}
