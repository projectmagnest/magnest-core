package io.projectmagnest.core.users.adapter.inbound.rest

import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldStartWith
import io.projectmagnest.core.testing.ComponentTest
import io.projectmagnest.core.users.adapter.outbound.persistence.jooq.tables.references.ONE_TIME_LINK
import io.projectmagnest.core.users.api.InvitationsFacade
import io.projectmagnest.core.users.api.NewAccount
import io.projectmagnest.core.users.api.UserSummary
import io.projectmagnest.core.users.api.UsersFacade
import io.projectmagnest.core.users.elementsList
import io.projectmagnest.core.users.signedInAs
import org.jooq.DSLContext
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.delete
import org.springframework.test.web.servlet.get
import org.springframework.test.web.servlet.post
import tools.jackson.databind.JsonNode
import tools.jackson.databind.ObjectMapper
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.UUID

@ComponentTest
class InvitationsComponentTest(
    @Autowired private val mockMvc: MockMvc,
    @Autowired private val users: UsersFacade,
    @Autowired private val invitations: InvitationsFacade,
    @Autowired private val dsl: DSLContext,
    @Autowired private val json: ObjectMapper,
) {
    private lateinit var alex: UserSummary

    @BeforeEach
    fun admin() {
        alex = users.createFirstAdmin(NewAccount("alex", "Alex", "secret", null))
    }

    @AfterEach
    fun cleanUp() {
        // Invitations refer to their admin without a foreign key (created_by), so they go first.
        dsl.execute("DELETE FROM users.one_time_link")
        dsl.execute("DELETE FROM users.app_user")
    }

    private fun create(): String {
        val body =
            mockMvc
                .post("/api/v1/admin/invitations") {
                    with(signedInAs(alex))
                    with(csrf())
                }.andExpect {
                    status { isCreated() }
                    header { string("Cache-Control", "no-store") }
                }.andReturn()
                .response.contentAsString
        return json.readTree(body)["path"].asString()
    }

    private fun page(
        limit: Int,
        after: String?,
    ): JsonNode {
        val body =
            mockMvc
                .get("/api/v1/admin/invitations") {
                    with(signedInAs(alex))
                    param("limit", limit.toString())
                    after?.let { param("after", it) }
                }.andExpect { status { isOk() } }
                .andReturn()
                .response.contentAsString
        return json.readTree(body)
    }

    @Test
    @Tag("CORE-USER-1")
    fun `an admin creates a link that is stored only as a hash`() {
        val path = create()

        path shouldStartWith "/join/"
        val token = path.removePrefix("/join/")
        dsl.fetchCount(dsl.selectFrom("users.one_time_link").where("kind = 'invitation' AND user_id IS NULL")) shouldBe
            1
        dsl.fetchCount(dsl.selectFrom("users.one_time_link").where("token_start = ?", token.take(6))) shouldBe 1
        invitations.checkInvitation(token).invitedBy shouldBe "Alex"
    }

    @Test
    @Tag("CORE-USER-3")
    fun `only admins reach the invitations`() {
        val mark = invitations.join(create().removePrefix("/join/"), NewAccount("mark", "Mark", "secret", null))

        mockMvc.get("/api/v1/admin/invitations").andExpect { status { isUnauthorized() } }
        mockMvc.get("/api/v1/admin/invitations") { with(signedInAs(mark)) }.andExpect { status { isForbidden() } }
        mockMvc
            .post("/api/v1/admin/invitations") {
                with(signedInAs(mark))
                with(csrf())
            }.andExpect { status { isForbidden() } }
    }

    @Test
    @Tag("CORE-USER-3")
    fun `the list of open invitations is walked in parts, newest first, also with equal times`() {
        // given: 4 made now, 3 more with the very same creation time
        repeat(4) { create() }
        val sameTime = OffsetDateTime.of(2026, 12, 19, 9, 0, 0, 123_456_000, ZoneOffset.UTC)
        repeat(3) { insertInvitation(createdAt = sameTime) }
        val expected =
            dsl
                .resultQuery(
                    "SELECT id FROM users.one_time_link WHERE kind = 'invitation' ORDER BY created_at DESC, id DESC",
                ).fetch()
                .map { it.get(0).toString() }

        // when
        val seen = mutableListOf<String>()
        var after: String? = null
        var pages = 0
        do {
            val page = page(limit = 2, after = after)
            seen += page["items"].elementsList().map { it["id"].asString() }
            after = page.get("nextCursor")?.takeUnless { it.isNull }?.asString()
            pages++
        } while (after != null)

        // then
        seen shouldContainExactly expected
        pages shouldBe 4
        page(10, null)["items"][0]["createdBy"]["displayName"].asString() shouldBe "Alex"
    }

    @Test
    @Tag("CORE-USER-3")
    fun `wrong paging parameters are answered with their own codes`() {
        mockMvc
            .get("/api/v1/admin/invitations") {
                with(signedInAs(alex))
                param("limit", "0")
            }.andExpect {
                status { isBadRequest() }
                jsonPath("$.code") { value("paging.limit-invalid") }
            }
        mockMvc
            .get("/api/v1/admin/invitations") {
                with(signedInAs(alex))
                param("after", "v1.abc.def")
            }.andExpect {
                status { isBadRequest() }
                jsonPath("$.code") { value("paging.cursor-invalid") }
            }
    }

    @Test
    @Tag("CORE-USER-3")
    fun `a cancelled link stops working at once and leaves the list`() {
        val token = create().removePrefix("/join/")
        val id = page(10, null)["items"][0]["id"].asString()

        mockMvc
            .delete("/api/v1/admin/invitations/$id") {
                with(signedInAs(alex))
                with(csrf())
            }.andExpect { status { isNoContent() } }

        page(10, null)["items"].size() shouldBe 0
        mockMvc
            .post("/api/v1/admin/invitations") {
                with(signedInAs(alex))
                with(csrf())
            }.andExpect { status { isCreated() } }
        runCatching { invitations.checkInvitation(token) }.exceptionOrNull()?.message shouldBe
            "This invitation does not work (any more)."
        mockMvc
            .delete("/api/v1/admin/invitations/$id") {
                with(signedInAs(alex))
                with(csrf())
            }.andExpect {
                status { isNotFound() }
                jsonPath("$.code") { value("users.invitation-not-found") }
            }
    }

    private fun insertInvitation(createdAt: OffsetDateTime) {
        dsl
            .insertInto(ONE_TIME_LINK)
            .set(ONE_TIME_LINK.ID, UUID.randomUUID())
            .set(ONE_TIME_LINK.KIND, "invitation")
            .set(ONE_TIME_LINK.TOKEN_HASH, UUID.randomUUID().toString().toByteArray())
            .set(ONE_TIME_LINK.TOKEN_START, "abcdef")
            .set(ONE_TIME_LINK.CREATED_BY, alex.id.value)
            .set(ONE_TIME_LINK.CREATED_AT, createdAt)
            .set(ONE_TIME_LINK.EXPIRES_AT, OffsetDateTime.now(ZoneOffset.UTC).plusDays(7))
            .execute()
    }
}
