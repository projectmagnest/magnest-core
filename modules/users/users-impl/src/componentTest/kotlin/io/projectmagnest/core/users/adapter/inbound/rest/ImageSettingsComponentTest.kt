package io.projectmagnest.core.users.adapter.inbound.rest

import io.kotest.matchers.shouldBe
import io.projectmagnest.core.testing.ComponentTest
import io.projectmagnest.core.users.adapter.outbound.persistence.jooq.tables.references.APP_USER
import io.projectmagnest.core.users.api.ImageSaveSettings
import io.projectmagnest.core.users.api.NewAccount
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
import org.springframework.test.web.servlet.put

/** Settings › Images and Admin › Images. */
@ComponentTest
class ImageSettingsComponentTest(
    @Autowired private val mockMvc: MockMvc,
    @Autowired private val users: UsersFacade,
    @Autowired private val dsl: DSLContext,
) {
    private lateinit var alex: UserSummary
    private lateinit var mark: UserSummary

    @BeforeEach
    fun users() {
        alex = dsl.insertUser("alex", "Alex", admin = true)
        mark = dsl.insertUser("mark", "Mark")
    }

    @AfterEach
    fun cleanUp() {
        dsl.execute("DELETE FROM users.app_user")
        dsl.execute(
            "UPDATE users.server_setting SET default_image_max_side = 1024, default_image_quality = 95, always_compress = FALSE",
        )
    }

    private fun changeOwn(
        user: UserSummary,
        body: String,
    ): ResultActionsDsl =
        mockMvc.put("/api/v1/users/me/image-settings") {
            with(signedInAs(user))
            with(csrf())
            contentType = MediaType.APPLICATION_JSON
            content = body
        }

    private fun changeServer(
        user: UserSummary,
        body: String,
    ): ResultActionsDsl =
        mockMvc.put("/api/v1/admin/image-settings") {
            with(signedInAs(user))
            with(csrf())
            contentType = MediaType.APPLICATION_JSON
            content = body
        }

    @Test
    @Tag("CORE-IMG-14")
    fun `every user starts with 1024 px and 95 percent and changes them at any time`() {
        mockMvc.get("/api/v1/users/me/image-settings") { with(signedInAs(mark)) }.andExpect {
            status { isOk() }
            jsonPath("$.maxSide") { value(1024) }
            jsonPath("$.quality") { value(95) }
            jsonPath("$.alwaysCompress") { value(false) }
        }

        changeOwn(mark, """{"maxSide":1280,"quality":90}""").andExpect {
            status { isOk() }
            jsonPath("$.maxSide") { value(1280) }
            jsonPath("$.quality") { value(90) }
        }
        users.imageSaveSettings(mark.id) shouldBe ImageSaveSettings(true, 1280, 90, false)
        users.imageSaveSettings(alex.id)?.maxSide shouldBe 1024
    }

    @Test
    @Tag("CORE-IMG-14")
    fun `sizes and qualities that are not offered are refused`() {
        changeOwn(mark, """{"maxSide":2560,"quality":95}""").andExpect {
            status { isUnprocessableContent() }
            jsonPath("$.code") { value("users.image-settings-invalid") }
        }
        changeOwn(mark, """{"maxSide":1024,"quality":50}""").andExpect { status { isUnprocessableContent() } }
        users.imageSaveSettings(mark.id)?.maxSide shouldBe 1024
    }

    @Test
    @Tag("CORE-IMG-15")
    fun `the admin's default applies to accounts created from then on, existing users keep theirs`() {
        mockMvc.get("/api/v1/admin/image-settings") { with(signedInAs(alex)) }.andExpect {
            status { isOk() }
            jsonPath("$.defaultMaxSide") { value(1024) }
            jsonPath("$.defaultQuality") { value(95) }
            jsonPath("$.alwaysCompress") { value(false) }
        }

        changeServer(alex, """{"defaultMaxSide":1080,"defaultQuality":100,"alwaysCompress":false}""").andExpect {
            status { isOk() }
            jsonPath("$.defaultMaxSide") { value(1080) }
        }

        users.imageSaveSettings(mark.id)?.maxSide shouldBe 1024
        dsl.execute("DELETE FROM users.app_user")
        val newcomer = users.createFirstAdmin(NewAccount("robin", "Robin", "secret", null))
        users.imageSaveSettings(newcomer.id) shouldBe ImageSaveSettings(true, 1080, 100, false)
    }

    @Test
    @Tag("CORE-IMG-3")
    fun `a new account starts on compressed`() {
        dsl.execute("DELETE FROM users.app_user")
        val newcomer = users.createFirstAdmin(NewAccount("robin", "Robin", "secret", null))
        dsl
            .select(APP_USER.IMAGE_SAVE_MODE)
            .from(APP_USER)
            .where(APP_USER.ID.eq(newcomer.id.value))
            .fetchSingle()
            .value1() shouldBe "compressed"
    }

    @Test
    @Tag("CORE-IMG-16")
    fun `always compress applies to every user at once, admins included`() {
        changeServer(alex, """{"defaultMaxSide":1024,"defaultQuality":95,"alwaysCompress":true}""").andExpect {
            status { isOk() }
            jsonPath("$.alwaysCompress") { value(true) }
        }

        mockMvc.get("/api/v1/users/me/image-settings") { with(signedInAs(mark)) }.andExpect {
            jsonPath("$.alwaysCompress") { value(true) }
        }
        users.imageSaveSettings(mark.id)?.alwaysCompress shouldBe true
        users.imageSaveSettings(alex.id)?.alwaysCompress shouldBe true
    }

    @Test
    @Tag("CORE-IMG-15")
    fun `members cannot read or change the server's settings`() {
        mockMvc.get("/api/v1/admin/image-settings") { with(signedInAs(mark)) }.andExpect { status { isForbidden() } }
        changeServer(mark, """{"defaultMaxSide":1280,"defaultQuality":100,"alwaysCompress":true}""").andExpect {
            status { isForbidden() }
        }
        changeServer(alex, """{"defaultMaxSide":2000,"defaultQuality":95,"alwaysCompress":true}""").andExpect {
            status { isUnprocessableContent() }
        }
        users.imageSaveSettings(mark.id)?.alwaysCompress shouldBe false
    }
}
