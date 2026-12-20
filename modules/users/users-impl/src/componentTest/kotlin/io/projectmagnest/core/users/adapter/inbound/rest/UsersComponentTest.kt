package io.projectmagnest.core.users.adapter.inbound.rest

import io.kotest.matchers.collections.shouldBeSortedWith
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.projectmagnest.core.common.error.MagnestException
import io.projectmagnest.core.testing.ComponentTest
import io.projectmagnest.core.users.adapter.outbound.persistence.jooq.tables.references.APP_USER
import io.projectmagnest.core.users.adapter.outbound.persistence.jooq.tables.references.USER_ROLE
import io.projectmagnest.core.users.api.Role
import io.projectmagnest.core.users.api.UserDisabled
import io.projectmagnest.core.users.api.UserId
import io.projectmagnest.core.users.api.UserSummary
import io.projectmagnest.core.users.api.UsersFacade
import io.projectmagnest.core.users.application.usecase.UserAdministrationUseCase
import io.projectmagnest.core.users.elementsList
import io.projectmagnest.core.users.insertUser
import io.projectmagnest.core.users.signedInAs
import org.jooq.DSLContext
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf
import org.springframework.test.context.event.ApplicationEvents
import org.springframework.test.context.event.RecordApplicationEvents
import org.springframework.test.web.servlet.MockHttpServletRequestDsl
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.ResultActionsDsl
import org.springframework.test.web.servlet.delete
import org.springframework.test.web.servlet.get
import org.springframework.test.web.servlet.post
import org.springframework.test.web.servlet.put
import tools.jackson.databind.JsonNode
import tools.jackson.databind.ObjectMapper
import java.time.Instant
import java.util.UUID
import java.util.concurrent.CyclicBarrier
import java.util.concurrent.Executors

@ComponentTest
@RecordApplicationEvents
class UsersComponentTest(
    @Autowired private val mockMvc: MockMvc,
    @Autowired private val facade: UsersFacade,
    @Autowired private val administration: UserAdministrationUseCase,
    @Autowired private val dsl: DSLContext,
    @Autowired private val json: ObjectMapper,
) {
    private lateinit var alex: UserSummary
    private lateinit var mark: UserSummary

    @BeforeEach
    fun users() {
        alex = insert("alex", "Alex", admin = true)
        mark = insert("mark", "Mark Lysenko")
    }

    @AfterEach
    fun cleanUp() {
        dsl.execute("DELETE FROM users.one_time_link")
        dsl.execute("DELETE FROM users.app_user")
    }

    private fun insert(
        username: String,
        displayName: String,
        admin: Boolean = false,
        disabled: Boolean = false,
    ): UserSummary = dsl.insertUser(username, displayName, admin, disabled)

    private fun read(actions: ResultActionsDsl): JsonNode = json.readTree(actions.andReturn().response.contentAsString)

    private fun list(
        q: String? = null,
        limit: Int = 50,
        after: String? = null,
    ): JsonNode =
        read(
            mockMvc
                .get("/api/v1/admin/users") {
                    with(signedInAs(alex))
                    q?.let { param("q", it) }
                    param("limit", limit.toString())
                    after?.let { param("after", it) }
                }.andDo {
                    handle { result ->
                        check(result.response.status == 200) { result.response.contentAsString }
                    }
                },
        )

    private fun change(
        method: String,
        path: String,
        by: UserSummary = alex,
    ): ResultActionsDsl {
        val url = "/api/v1/admin/users$path"
        val setup: MockHttpServletRequestDsl.() -> Unit = {
            with(signedInAs(by))
            with(csrf())
        }
        val actions =
            when (method) {
                "PUT" -> mockMvc.put(url, dsl = setup)
                "DELETE" -> mockMvc.delete(url, dsl = setup)
                else -> mockMvc.post(url, dsl = setup)
            }
        // The answer in the failure message, when an expectation does not hold.
        return actions.andDo {
            handle { result ->
                println("$method $url -> ${result.response.status} ${result.response.contentAsString}")
            }
        }
    }

    @Test
    @Tag("CORE-USER-4")
    fun `the list shows what admins may see and nothing a user keeps`() {
        facade.recordUse(mark.id, Instant.parse("2026-12-19T08:00:00Z"))

        val items = list()["items"].elementsList()

        items.map { it["username"].asString() } shouldContainExactly listOf("alex", "mark")
        val row = items[1]
        row.propertyNames().toList() shouldContainExactlyInAnyOrder
            listOf(
                "id",
                "username",
                "displayName",
                "roles",
                "status",
                "joinedAt",
                "lastUsedAt",
                "storageBytes",
                "isYou",
                // null here (component tests write nulls): see the integration test for the app's JSON
                "secondFactorSince",
                "deletion",
            )
        row["roles"].elementsList().map { it.asString() } shouldContainExactly listOf("member")
        row["status"].asString() shouldBe "active"
        row["lastUsedAt"].asString() shouldBe "2026-12-19T08:00:00Z"
        row["storageBytes"].asLong() shouldBe 0
        row["isYou"].asBoolean() shouldBe false
        items[0]["isYou"].asBoolean() shouldBe true
        items[0]["roles"].elementsList().map { it.asString() } shouldContainExactly listOf("admin", "member")
    }

    @Test
    @Tag("CORE-USER-4")
    fun `120 users load in parts by name ignoring case, each once, and a search finds name or username`() {
        // given: equal display names to tell apart by id, mixed case
        repeat(118) { insert("user$it", if (it % 3 == 0) "same name" else "Name ${it % 40}") }

        // when
        val seen = mutableListOf<JsonNode>()
        var after: String? = null
        do {
            val page = list(limit = 7, after = after)
            seen += page["items"].elementsList()
            after = page["nextCursor"]?.takeUnless { it.isNull }?.asString()
        } while (after != null)

        // then
        seen.map { it["id"].asString() }.toSet() shouldHaveSize 120
        seen.map { it["displayName"].asString().lowercase() to it["id"].asString() } shouldBeSortedWith
            compareBy({ it.first }, { it.second })
        list(q = "LYSENKO")["items"].elementsList().map { it["username"].asString() } shouldContainExactly
            listOf("mark")
        // the search keeps the order of the whole list
        list(q = "user11")["items"].elementsList().map { it["username"].asString() } shouldContainExactly
            seen.map { it["username"].asString() }.filter { "user11" in it }
        list(q = "100%")["items"].size() shouldBe 0
    }

    @Test
    @Tag("CORE-USER-4")
    fun `a cursor works only with the same search, and a too long search is refused`() {
        repeat(5) { insert("u$it", "Mark $it") }
        val cursor = list(q = "mark", limit = 2)["nextCursor"].asString()

        mockMvc
            .get("/api/v1/admin/users") {
                with(signedInAs(alex))
                param("q", "u")
                param("after", cursor)
            }.andExpect { jsonPath("$.code") { value("paging.cursor-invalid") } }
        mockMvc
            .get("/api/v1/admin/users") {
                with(signedInAs(alex))
                param("q", "x".repeat(101))
            }.andExpect {
                status { isBadRequest() }
                jsonPath("$.code") { value("users.search-invalid") }
            }
    }

    @Test
    @Tag("CORE-USER-4")
    fun `only admins reach user management`() {
        mockMvc.get("/api/v1/admin/users").andExpect { status { isUnauthorized() } }
        mockMvc.get("/api/v1/admin/users") { with(signedInAs(mark)) }.andExpect { status { isForbidden() } }
        change("PUT", "/${mark.id.value}/roles/admin", by = mark).andExpect { status { isForbidden() } }
    }

    @Test
    @Tag("CORE-USER-5")
    @Tag("CORE-USER-6")
    fun `an admin gives and removes the Admin role, and the last admin keeps it`() {
        change("PUT", "/${mark.id.value}/roles/admin").andExpect {
            status { isOk() }
            jsonPath("$.roles[0]") { value("admin") }
        }
        facade.findActiveUser(mark.id)?.roles shouldBe setOf(Role.ADMIN, Role.MEMBER)
        mark = mark.copy(roles = setOf(Role.ADMIN, Role.MEMBER))

        change("DELETE", "/${alex.id.value}/roles/admin").andExpect { jsonPath("$.isYou") { value(true) } }
        change("DELETE", "/${mark.id.value}/roles/admin", by = mark).andExpect {
            status { isConflict() }
            jsonPath("$.code") { value("users.last-admin") }
        }
        read(mockMvc.get("/api/v1/admin/users/counts") { with(signedInAs(mark)) })["current"].asInt() shouldBe 2
    }

    @Test
    @Tag("CORE-USER-9")
    fun `disabling keeps the account and its roles, tells other contexts, and enabling brings it back`(
        events: ApplicationEvents,
    ) {
        val olena = insert("olena", "Olena", admin = true)

        change("POST", "/${olena.id.value}/disable").andExpect { jsonPath("$.status") { value("disabled") } }

        facade.findActiveUser(olena.id) shouldBe null
        events.stream(UserDisabled::class.java).toList() shouldContainExactly listOf(UserDisabled(olena.id))
        change(
            "PUT",
            "/${olena.id.value}/roles/admin",
        ).andExpect { jsonPath("$.code") { value("users.user-disabled") } }
        change("POST", "/${alex.id.value}/disable").andExpect { jsonPath("$.code") { value("users.not-yourself") } }

        change("POST", "/${olena.id.value}/enable").andExpect { jsonPath("$.status") { value("active") } }
        facade.findActiveUser(olena.id)?.roles shouldBe setOf(Role.ADMIN, Role.MEMBER)
        change("POST", "/${UUID.randomUUID()}/enable").andExpect { status { isNotFound() } }
    }

    @Test
    @Tag("CORE-USER-6")
    fun `two admins removing each other at the same moment leave one active admin`() {
        val olena = insert("olena", "Olena", admin = true)
        repeat(ROUNDS) { round ->
            // given: both are active admins
            administration.enable(alex.id, olena.id)
            administration.grantAdmin(alex.id, olena.id)
            val actions: List<Pair<() -> Any, () -> Any>> =
                listOf(
                    { administration.revokeAdmin(alex.id, olena.id) } to
                        { administration.revokeAdmin(olena.id, alex.id) },
                    { administration.disable(alex.id, olena.id) } to
                        { administration.revokeAdmin(olena.id, alex.id) },
                )
            val (first, second) = actions[round % actions.size]

            // when
            val outcomes = race(first, second)

            // then
            outcomes.count { it == null } shouldBe 1
            outcomes.filterNotNull().single().shouldBeInstanceOf<MagnestException>()
            activeAdmins() shouldBe 1
            // put both back for the next round
            restoreAdmin(alex)
        }
    }

    private fun race(vararg actions: () -> Any): List<Throwable?> {
        val barrier = CyclicBarrier(actions.size)
        Executors.newFixedThreadPool(actions.size).use { pool ->
            return actions
                .map { action ->
                    pool.submit<Throwable?> {
                        barrier.await()
                        runCatching(action).exceptionOrNull()
                    }
                }.map { it.get() }
        }
    }

    private fun activeAdmins(): Int =
        dsl.fetchCount(
            dsl
                .selectOne()
                .from(APP_USER)
                .join(USER_ROLE)
                .on(USER_ROLE.USER_ID.eq(APP_USER.ID))
                .where(USER_ROLE.ROLE.eq("admin"))
                .and(APP_USER.DISABLED_AT.isNull),
        )

    private fun restoreAdmin(user: UserSummary) {
        dsl
            .update(APP_USER)
            .setNull(APP_USER.DISABLED_AT)
            .where(APP_USER.ID.eq(user.id.value))
            .execute()
        dsl
            .insertInto(USER_ROLE)
            .set(USER_ROLE.USER_ID, user.id.value)
            .set(USER_ROLE.ROLE, "admin")
            .onConflictDoNothing()
            .execute()
    }

    private companion object {
        const val ROUNDS = 20
    }
}
