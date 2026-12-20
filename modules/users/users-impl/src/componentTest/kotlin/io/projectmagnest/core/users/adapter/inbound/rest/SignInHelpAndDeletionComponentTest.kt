package io.projectmagnest.core.users.adapter.inbound.rest

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.projectmagnest.core.common.error.MagnestException
import io.projectmagnest.core.testing.ComponentTest
import io.projectmagnest.core.users.FakeAccountAccess
import io.projectmagnest.core.users.adapter.inbound.schedule.UsersCleanupJob
import io.projectmagnest.core.users.adapter.outbound.persistence.jooq.tables.references.APP_USER
import io.projectmagnest.core.users.api.AccountRecoveryFacade
import io.projectmagnest.core.users.api.UserDeleted
import io.projectmagnest.core.users.api.UserPurged
import io.projectmagnest.core.users.api.UserRestored
import io.projectmagnest.core.users.api.UserSummary
import io.projectmagnest.core.users.api.UsersFacade
import io.projectmagnest.core.users.elementsList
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
import org.springframework.test.context.event.ApplicationEvents
import org.springframework.test.context.event.RecordApplicationEvents
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.ResultActionsDsl
import org.springframework.test.web.servlet.get
import org.springframework.test.web.servlet.post
import tools.jackson.databind.JsonNode
import tools.jackson.databind.ObjectMapper
import java.time.Duration
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneOffset

@ComponentTest
@RecordApplicationEvents
class SignInHelpAndDeletionComponentTest(
    @Autowired private val mockMvc: MockMvc,
    @Autowired private val users: UsersFacade,
    @Autowired private val recovery: AccountRecoveryFacade,
    @Autowired private val access: FakeAccountAccess,
    @Autowired private val cleanup: UsersCleanupJob,
    @Autowired private val dsl: DSLContext,
    @Autowired private val json: ObjectMapper,
) {
    private lateinit var alex: UserSummary
    private lateinit var mark: UserSummary

    @BeforeEach
    fun users() {
        alex = dsl.insertUser("alex", "Alex", admin = true)
        mark = dsl.insertUser("mark", "Mark Lysenko")
    }

    @AfterEach
    fun cleanUp() {
        access.since.clear()
        dsl.execute("DELETE FROM users.account_notice")
        dsl.execute("DELETE FROM users.one_time_link")
        dsl.execute("DELETE FROM users.app_user")
    }

    private fun post(
        path: String,
        body: String? = null,
        by: UserSummary = alex,
    ): ResultActionsDsl =
        mockMvc
            .post("/api/v1/admin/users$path") {
                with(signedInAs(by))
                with(csrf())
                body?.let {
                    contentType = MediaType.APPLICATION_JSON
                    content = it
                }
            }.andDo { handle { println("POST $path -> ${it.response.status} ${it.response.contentAsString}") } }

    private fun read(actions: ResultActionsDsl): JsonNode = json.readTree(actions.andReturn().response.contentAsString)

    private fun list(
        status: String,
        limit: Int = 50,
        after: String? = null,
    ): JsonNode =
        read(
            mockMvc.get("/api/v1/admin/users") {
                with(signedInAs(alex))
                param("status", status)
                param("limit", limit.toString())
                after?.let { param("after", it) }
            },
        )

    private fun delete(
        user: UserSummary,
        typed: String = user.username,
    ) = post("/${user.id.value}/delete", """{"confirmUsername":"$typed"}""")

    private fun deletedDaysAgo(
        user: UserSummary,
        days: Long,
    ) {
        dsl
            .update(APP_USER)
            .set(APP_USER.DELETED_AT, OffsetDateTime.now(ZoneOffset.UTC).minusDays(days))
            .where(APP_USER.ID.eq(user.id.value))
            .execute()
    }

    @Test
    @Tag("CORE-USER-7")
    fun `an admin creates a reset link that works, shown once, and a new one makes the older one invalid`() {
        val first = post("/${mark.id.value}/reset-link")
        first.andExpect {
            status { isCreated() }
            header { string("Cache-Control", "no-store") }
        }
        val firstToken = read(first)["path"].asString().removePrefix("/reset-password/")
        recovery.checkResetLink(firstToken).id shouldBe mark.id

        val second = read(post("/${mark.id.value}/reset-link"))["path"].asString().removePrefix("/reset-password/")

        recovery.checkResetLink(second).id shouldBe mark.id
        shouldThrow<MagnestException> { recovery.checkResetLink(firstToken) }.code shouldBe "users.link-invalid"
        post("/${mark.id.value}/reset-link", by = mark).andExpect { status { isForbidden() } }
        val ira = dsl.insertUser("ira", "Ira", disabled = true)
        post("/${ira.id.value}/reset-link").andExpect {
            status { isUnprocessableContent() }
            jsonPath("$.code") { value("users.user-disabled") }
        }
    }

    @Test
    @Tag("CORE-USER-8")
    fun `an admin sees since when a second factor is on and turns it off once`() {
        access.since[mark.id] = Instant.parse("2026-11-04T09:00:00Z")
        read(mockMvc.get("/api/v1/admin/users/${mark.id.value}") { with(signedInAs(alex)) })["secondFactorSince"]
            .asString() shouldBe "2026-11-04T09:00:00Z"

        val off = read(post("/${mark.id.value}/second-factor/turn-off").andExpect { status { isOk() } })

        off["secondFactorSince"]?.takeUnless { it.isNull }.shouldBeNull()
        access.since[mark.id].shouldBeNull()
        post("/${mark.id.value}/second-factor/turn-off").andExpect {
            status { isConflict() }
            jsonPath("$.code") { value("users.second-factor-off") }
        }
    }

    @Test
    @Tag("CORE-USER-10")
    fun `deleting needs the typed username, and the account is listed as deleted and can be restored`(
        events: ApplicationEvents,
    ) {
        delete(mark, "marc").andExpect { jsonPath("$.code") { value("users.confirmation-mismatch") } }
        delete(alex).andExpect { jsonPath("$.code") { value("users.not-yourself") } }
        val cursor = list("current", limit = 1)["nextCursor"].asString()

        val deleted = read(delete(mark, " Mark ").andExpect { status { isOk() } })

        deleted["status"].asString() shouldBe "deleted"
        deleted["deletion"]["deletedBy"]["displayName"].asString() shouldBe "Alex"
        val deletedAt = Instant.parse(deleted["deletion"]["deletedAt"].asString())
        Instant.parse(deleted["deletion"]["removedAt"].asString()) shouldBe deletedAt + Duration.ofDays(30)
        events.stream(UserDeleted::class.java).toList() shouldContainExactly listOf(UserDeleted(mark.id))
        users.findActiveUser(mark.id).shouldBeNull()
        users.findAccountId("mark") shouldBe mark.id // the username stays reserved
        list("current")["items"].elementsList().map { it["username"].asString() } shouldContainExactly listOf("alex")
        list("deleted")["items"].elementsList().map { it["username"].asString() } shouldContainExactly listOf("mark")
        read(mockMvc.get("/api/v1/admin/users/counts") { with(signedInAs(alex)) }).let {
            it["current"].asInt() shouldBe 1
            it["deleted"].asInt() shouldBe 1
        }
        mockMvc
            .get("/api/v1/admin/users") {
                with(signedInAs(alex))
                param("status", "deleted")
                param("after", cursor)
            }.andExpect { jsonPath("$.code") { value("paging.cursor-invalid") } }
        delete(mark).andExpect { status { isNotFound() } }

        val restored = read(post("/${mark.id.value}/restore").andExpect { status { isOk() } })

        restored["status"].asString() shouldBe "active"
        restored["deletion"]?.takeUnless { it.isNull }.shouldBeNull()
        users.findActiveUser(mark.id).shouldNotBeNull()
        events.stream(UserRestored::class.java).toList() shouldContainExactly listOf(UserRestored(mark.id))
    }

    @Test
    @Tag("CORE-USER-10")
    fun `after 30 days the account is gone from the list, cannot be restored and the clean-up removes it`(
        events: ApplicationEvents,
    ) {
        val olena = dsl.insertUser("olena", "Olena", admin = true)
        val dan = dsl.insertUser("dan", "Dan")
        delete(mark)
        read(post("/${dan.id.value}/delete", """{"confirmUsername":"dan"}""", by = olena))
        delete(olena)
        deletedDaysAgo(mark, 31)
        deletedDaysAgo(olena, 31)

        list("deleted")["items"].elementsList().map { it["username"].asString() } shouldContainExactly listOf("dan")
        post("/${mark.id.value}/restore").andExpect { status { isNotFound() } }

        cleanup.run()

        events.stream(UserPurged::class.java).toList().map { it.userId } shouldContainExactlyInAnyOrder
            listOf(mark.id, olena.id)
        users.findAccountId("mark").shouldBeNull() // the username is free again
        users.findAccountId("olena").shouldBeNull()
        // olena deleted dan and is removed now: her name stays with the deletion
        list("deleted")["items"][0]["deletion"]["deletedBy"]["displayName"].asString() shouldBe "Olena"
    }

    @Test
    @Tag("CORE-USER-10")
    fun `deleted accounts load in parts, newest deletion first, each once`() {
        val deleted =
            (1..23).map { n ->
                dsl.insertUser("user$n", "User $n").also {
                    delete(it)
                    deletedDaysAgo(it, (n % 5).toLong())
                }
            }
        val seen = mutableListOf<JsonNode>()
        var cursor: String? = null
        do {
            val page = list("deleted", limit = 7, after = cursor)
            seen += page["items"].elementsList()
            cursor = page["nextCursor"]?.takeUnless { it.isNull }?.asString()
        } while (cursor != null)

        seen.map { it["username"].asString() }.toSet() shouldBe deleted.map { it.username }.toSet()
        seen.size shouldBe 23
        val order = seen.map { Instant.parse(it["deletion"]["deletedAt"].asString()) to it["id"].asString() }
        order shouldBe
            order.sortedWith(compareByDescending<Pair<Instant, String>> { it.first }.thenByDescending { it.second })
    }
}
